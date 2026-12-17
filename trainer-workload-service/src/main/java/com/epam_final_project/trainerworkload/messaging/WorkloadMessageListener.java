package com.epam_final_project.trainerworkload.messaging;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.logging.TransactionIds;
import com.epam_final_project.trainerworkload.service.TrainerWorkloadService;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.jms.support.JmsHeaders;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Component;

/**
 * Consumes trainer workload notifications from the workload queue (one of several competing consumers: each
 * message is processed by exactly one thread of one instance; see {@code spring.jms.listener.*-concurrency}).
 * <p>
 * The parameter is Spring's {@link Message} (payload + headers), not a JMS message: Spring manages the
 * connection, session, acknowledgement and redelivery. Outcomes:
 * <ul>
 *   <li><b>processed</b>: the method returns, the transacted session commits, the message is acknowledged;</li>
 *   <li><b>invalid</b> ({@link InvalidWorkloadMessageException}): moved to the DLQ at once, no redelivery (it would
 *       fail the same way every time);</li>
 *   <li><b>processing failed</b> (database error, ...): rethrown, the session rolls back and ActiveMQ redelivers
 *       with exponential backoff; on the {@code app.jms.max-delivery-attempts}-th delivery it is moved to the DLQ
 *       ({@link DeadLetterReason#RETRIES_EXHAUSTED}) instead.</li>
 * </ul>
 * Redeliveries and concurrent consumers are harmless: {@link TrainerWorkloadService#processWorkload} is
 * idempotent by training ID and order-independent (a DELETE that overtakes its ADD leaves a tombstone).
 */
@Component
public class WorkloadMessageListener {

    /** JMS property with the X-Transaction-ID of the main-app request that caused the message. */
    public static final String TRANSACTION_ID_PROPERTY = TransactionIds.MESSAGE_PROPERTY;
    /** ActiveMQ's delivery count: 1 for the first delivery, +1 for each redelivery. */
    static final String DELIVERY_COUNT_PROPERTY = "JMSXDeliveryCount";

    private static final Logger log = LoggerFactory.getLogger(WorkloadMessageListener.class);

    private final WorkloadMessageReader reader;
    private final TrainerWorkloadService workloadService;
    private final DeadLetterPublisher deadLetterPublisher;
    private final MeterRegistry meterRegistry;
    private final int maxDeliveryAttempts;

    public WorkloadMessageListener(WorkloadMessageReader reader,
                                   TrainerWorkloadService workloadService,
                                   DeadLetterPublisher deadLetterPublisher,
                                   MeterRegistry meterRegistry,
                                   WorkloadJmsProperties properties) {
        this.reader = reader;
        this.workloadService = workloadService;
        this.deadLetterPublisher = deadLetterPublisher;
        this.meterRegistry = meterRegistry;
        this.maxDeliveryAttempts = properties.maxDeliveryAttempts();
    }

    /**
     * One message = one transaction in the logs: {@code [TRANSACTION START]} and {@code [TRANSACTION END]} (with the
     * outcome and duration) frame the {@code [OPERATION]} lines of the service and repository, and every line
     * carries the main app's transaction ID through the MDC. A message without a usable ID gets a new one.
     */
    @JmsListener(destination = "${app.jms.queues.workload}", containerFactory = WorkloadJmsConfig.LISTENER_FACTORY)
    public void onMessage(Message<?> message) {
        Object received = message.getHeaders().get(TRANSACTION_ID_PROPERTY);
        String transactionId = TransactionIds.reuseOrCreate(received);
        MDC.put(TransactionIds.MDC_KEY, transactionId);
        Object messageId = message.getHeaders().get(JmsHeaders.MESSAGE_ID);
        int deliveryCount = deliveryCount(message);
        long start = System.nanoTime();
        if (!transactionId.equals(received)) {
            log.info("Message {} has no usable transactionId property, using a new one", messageId);
        }
        log.info("[TRANSACTION START] message={} delivery={} transactionId={}", messageId, deliveryCount,
                transactionId);
        Outcome outcome = Outcome.FAILED;
        try {
            outcome = handle(message, deliveryCount, messageId);
        } finally {
            long millis = (System.nanoTime() - start) / 1_000_000;
            if (outcome == Outcome.FAILED) {
                log.warn("[TRANSACTION END] message={} outcome={} duration={}ms transactionId={}", messageId,
                        outcome, millis, transactionId);
            } else {
                log.info("[TRANSACTION END] message={} outcome={} duration={}ms transactionId={}", messageId,
                        outcome, millis, transactionId);
            }
            MDC.remove(TransactionIds.MDC_KEY);
        }
    }

    /** How a delivery ended. */
    enum Outcome {
        /** Applied (or recognised as a duplicate) and acknowledged. */
        PROCESSED,
        /** Moved to the dead letter queue and acknowledged. */
        DEAD_LETTERED,
        /** Rolled back: ActiveMQ redelivers it. */
        FAILED
    }

    private Outcome handle(Message<?> message, int deliveryCount, Object messageId) {
        TrainerWorkloadRequestDto request;
        try {
            request = reader.read(message);
        } catch (InvalidWorkloadMessageException e) {
            deadLetterPublisher.deadLetter(message, e.getReason(), e.getMessage(), deliveryCount);
            return Outcome.DEAD_LETTERED;
        }

        try {
            workloadService.processWorkload(request);
        } catch (RuntimeException e) {
            if (deliveryCount >= maxDeliveryAttempts) {
                deadLetterPublisher.deadLetter(message, DeadLetterReason.RETRIES_EXHAUSTED,
                        e.getClass().getSimpleName() + ": " + e.getMessage(), deliveryCount);
                return Outcome.DEAD_LETTERED;
            }
            log.warn("Processing workload message {} (training {}) failed on delivery {}/{}, will be redelivered: {}",
                    messageId, request.trainingId(), deliveryCount, maxDeliveryAttempts, e.toString());
            throw e;
        }

        meterRegistry.counter("workload.messages.processed", "action", request.actionType().name()).increment();
        if (deliveryCount > 1) {
            meterRegistry.counter("workload.messages.redelivered").increment();
            log.info("Workload message {} (training {}) processed on delivery {}", messageId, request.trainingId(),
                    deliveryCount);
        }
        return Outcome.PROCESSED;
    }

    /**
     * ActiveMQ's {@value #DELIVERY_COUNT_PROPERTY}, which Spring maps into the headers. Should a broker not
     * provide it, a redelivered message counts as the second delivery.
     */
    static int deliveryCount(Message<?> message) {
        Object count = message.getHeaders().get(DELIVERY_COUNT_PROPERTY);
        if (count instanceof Number number) {
            return number.intValue();
        }
        if (count instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return Boolean.TRUE.equals(message.getHeaders().get(JmsHeaders.REDELIVERED)) ? 2 : 1;
    }
}

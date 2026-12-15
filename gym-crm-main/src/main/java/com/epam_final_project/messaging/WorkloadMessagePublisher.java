package com.epam_final_project.messaging;

import com.epam_final_project.domain.WorkloadOutboxEvent;
import com.epam_final_project.dto.training.workload.TrainerWorkloadRequestDto;
import com.epam_final_project.outbox.WorkloadOutbox;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jms.JmsException;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes outbox events to the trainer workload queue as persistent JSON messages, through Spring's
 * {@link JmsTemplate} (connection, session and producer handling, conversion and exception translation are
 * Spring's). For a persistent message outside a transaction the ActiveMQ client sends synchronously, so a
 * normal return means the broker has stored the message.
 * <p>
 * Properties set on every message, next to the {@code _type} set by the converter:
 * {@value #TRANSACTION_ID_PROPERTY} (the originating request's X-Transaction-ID, for tracing across the queue)
 * and {@value #OUTBOX_EVENT_ID_PROPERTY}. JMS property names must be Java identifiers, hence no dashes.
 */
@Component
public class WorkloadMessagePublisher {

    public static final String TRANSACTION_ID_PROPERTY = "transactionId";
    public static final String OUTBOX_EVENT_ID_PROPERTY = "outboxEventId";

    private static final Logger log = LoggerFactory.getLogger(WorkloadMessagePublisher.class);

    private final JmsTemplate jmsTemplate;
    private final String workloadQueue;

    public WorkloadMessagePublisher(JmsTemplate jmsTemplate,
                                    @Value("${app.jms.queues.workload:trainer.workload.queue}") String workloadQueue) {
        this.jmsTemplate = jmsTemplate;
        this.workloadQueue = workloadQueue;
    }

    /**
     * The immediate publish right after the business transaction committed, through the
     * {@code workloadMessaging} circuit breaker: while the broker is unreachable the circuit opens and
     * requests stop waiting for it ({@link CallNotPermittedException}); the outbox processor publishes later.
     */
    @CircuitBreaker(name = "workloadMessaging")
    public void publishWithCircuitBreaker(WorkloadOutboxEvent event) {
        publish(event);
    }

    /**
     * Sends the event without a circuit breaker (the outbox processor does its own backoff).
     *
     * @throws JmsException when the broker can't be reached or refuses the message
     */
    public void publish(WorkloadOutboxEvent event) {
        TrainerWorkloadRequestDto message = WorkloadOutbox.toRequest(event);
        jmsTemplate.convertAndSend(workloadQueue, message, jmsMessage -> {
            if (event.getTransactionId() != null) {
                jmsMessage.setStringProperty(TRANSACTION_ID_PROPERTY, event.getTransactionId());
            }
            if (event.getId() != null) {
                jmsMessage.setLongProperty(OUTBOX_EVENT_ID_PROPERTY, event.getId());
            }
            return jmsMessage;
        });
        log.info("Published workload {} for training {} (trainer {}, outbox event {}) to {}",
                message.actionType(), message.trainingId(), message.trainerUsername(), event.getId(), workloadQueue);
    }
}

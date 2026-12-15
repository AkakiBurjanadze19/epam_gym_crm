package com.epam_final_project.trainerworkload.messaging;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.support.JmsHeaders;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Moves a message that can't be processed to the dead letter queue ({@code app.jms.queues.dlq}).
 * <p>
 * The original body is kept as it was (text or bytes), so the message can be fixed and re-sent from the
 * ActiveMQ console. The {@code dlq*} properties say why and where it came from; {@code _type} and
 * {@code transactionId} are copied for tracing.
 * <p>
 * Called from inside the listener, the send uses the listener's transacted session (Spring exposes it to
 * {@link JmsTemplate}): the DLQ message and the acknowledgement of the original are committed together. If the
 * send fails, the exception propagates, the session rolls back and the original is redelivered: nothing is lost.
 */
@Component
public class DeadLetterPublisher {

    public static final String DLQ_REASON = "dlqReason";
    public static final String DLQ_ERROR = "dlqError";
    public static final String DLQ_ORIGINAL_DESTINATION = "dlqOriginalDestination";
    public static final String DLQ_ORIGINAL_MESSAGE_ID = "dlqOriginalMessageId";
    public static final String DLQ_DELIVERY_COUNT = "dlqDeliveryCount";
    public static final String DLQ_FAILED_AT = "dlqFailedAt";

    /** Error text kept on the DLQ message (enough to diagnose, without unbounded headers). */
    static final int MAX_ERROR_LENGTH = 1000;

    private static final Logger log = LoggerFactory.getLogger(DeadLetterPublisher.class);

    private final JmsTemplate jmsTemplate;
    private final MeterRegistry meterRegistry;
    private final String deadLetterQueue;
    private final String workloadQueue;

    public DeadLetterPublisher(JmsTemplate jmsTemplate, MeterRegistry meterRegistry, WorkloadJmsProperties properties) {
        this.jmsTemplate = jmsTemplate;
        this.meterRegistry = meterRegistry;
        this.deadLetterQueue = properties.queues().dlq();
        this.workloadQueue = properties.queues().workload();
    }

    public void deadLetter(Message<?> original, DeadLetterReason reason, String error, int deliveryCount) {
        Object messageId = original.getHeaders().get(JmsHeaders.MESSAGE_ID);
        jmsTemplate.convertAndSend(deadLetterQueue, original.getPayload(), dlqMessage -> {
            dlqMessage.setStringProperty(DLQ_REASON, reason.name());
            dlqMessage.setStringProperty(DLQ_ERROR, truncate(error));
            dlqMessage.setStringProperty(DLQ_ORIGINAL_DESTINATION, workloadQueue);
            if (messageId != null) {
                dlqMessage.setStringProperty(DLQ_ORIGINAL_MESSAGE_ID, messageId.toString());
            }
            dlqMessage.setIntProperty(DLQ_DELIVERY_COUNT, deliveryCount);
            dlqMessage.setStringProperty(DLQ_FAILED_AT, Instant.now().toString());
            copyStringHeader(original, WorkloadMessageReader.TYPE_ID_PROPERTY, dlqMessage);
            copyStringHeader(original, WorkloadMessageListener.TRANSACTION_ID_PROPERTY, dlqMessage);
            return dlqMessage;
        });

        Counter.builder("workload.messages.dead_lettered")
                .description("Workload messages moved to the dead letter queue")
                .tag("reason", reason.name())
                .register(meterRegistry)
                .increment();
        // Never the body: it is in the DLQ for whoever needs it, and logs travel further
        log.error("Workload message {} moved to {} after {} delivery(ies): {} - {}",
                messageId, deadLetterQueue, deliveryCount, reason, truncate(error));
    }

    private static void copyStringHeader(Message<?> original, String name, jakarta.jms.Message target)
            throws jakarta.jms.JMSException {
        Object value = original.getHeaders().get(name);
        if (value != null) {
            target.setStringProperty(name, value.toString());
        }
    }

    private static String truncate(String error) {
        if (error == null) {
            return "";
        }
        return error.length() <= MAX_ERROR_LENGTH ? error : error.substring(0, MAX_ERROR_LENGTH) + "...";
    }
}

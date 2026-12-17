package com.epam_final_project.trainerworkload.component;

import com.epam_final_project.trainerworkload.logging.TransactionIds;
import com.epam_final_project.trainerworkload.repository.TrainerTrainingSummaryRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.cucumber.spring.ScenarioScope;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Message;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.awaitility.Awaitility.await;

/**
 * State of one scenario and the driver of the service's inputs: sends notifications the way the main app does
 * (JSON text, {@code _type=trainerWorkload}, a {@code transactionId}), waits until the listener has applied
 * them, and reads the dead letter queue. Registered only in the Cucumber context ({@code @Import}), one per
 * scenario.
 */
@ScenarioScope
public class WorkloadComponentContext {

    static final String QUEUE = "trainer.workload.queue";
    static final String DLQ = "trainer.workload.dlq";
    static final String TYPE = "trainerWorkload";
    private static final Duration WAIT = Duration.ofSeconds(20);

    private final JmsTemplate jmsTemplate;
    private final TrainerTrainingSummaryRepository repository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private boolean unprocessedMessages;
    private String lastBody;
    private String lastType;
    private String invalidBody;
    private MvcResult lastResponse;

    public WorkloadComponentContext(ConnectionFactory connectionFactory, TrainerTrainingSummaryRepository repository) {
        this.jmsTemplate = new JmsTemplate(connectionFactory);
        this.repository = repository;
    }

    /** A clean start: no trainer documents and an empty dead letter queue. */
    void reset() {
        repository.deleteAll();
        jmsTemplate.setReceiveTimeout(100);
        while (jmsTemplate.receive(DLQ) != null) {
            // left over by an earlier scenario
        }
    }

    static Map<String, Object> notification(long trainingId, String trainerUsername, String firstName,
                                            String lastName, boolean active, LocalDate date, int minutes,
                                            String action) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("trainingId", trainingId);
        body.put("trainerUsername", trainerUsername);
        body.put("trainerFirstName", firstName);
        body.put("trainerLastName", lastName);
        body.put("isActive", active);
        body.put("trainingDate", date == null ? null : date.toString());
        body.put("trainingDuration", minutes);
        body.put("actionType", action);
        return body;
    }

    String toJson(Map<String, Object> body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Publishes a text message to the workload queue, as the main app does. */
    void send(String body, String type) {
        sendRaw(body, type);
        lastBody = body;
        lastType = type;
    }

    private void sendRaw(String body, String type) {
        jmsTemplate.send(QUEUE, session -> {
            Message message = session.createTextMessage(body);
            message.setStringProperty("_type", type);
            message.setStringProperty(TransactionIds.MESSAGE_PROPERTY, "component-" + UUID.randomUUID());
            return message;
        });
        unprocessedMessages = true;
    }

    void resendLast() {
        send(lastBody, lastType);
    }

    /** Sends a notification the service must reject; its body is what the dead letter must keep. */
    void sendInvalid(String body, String type) {
        send(body, type);
        invalidBody = body;
    }

    String invalidBody() {
        return invalidBody;
    }

    /**
     * Waits until every notification sent so far has been handled (applied, ignored or dead-lettered). The
     * test listener has one consumer, so messages are handled in order: once a probe notification sent last
     * has created its own trainer document, everything before it is done. Needed because ignored duplicates
     * and dead-lettered messages leave nothing to wait for.
     */
    void awaitProcessed() {
        if (!unprocessedMessages) {
            return;
        }
        String probe = "probe." + UUID.randomUUID();
        sendRaw(toJson(notification(1, probe, "Probe", "Trainer", true, LocalDate.of(2000, 1, 1), 1, "ADD")), TYPE);
        await().atMost(WAIT).until(() -> repository.existsByTrainerUsername(probe));
        unprocessedMessages = false;
    }

    Message receiveDeadLetter() {
        jmsTemplate.setReceiveTimeout(WAIT.toMillis());
        return jmsTemplate.receive(DLQ);
    }

    void setLastResponse(MvcResult lastResponse) {
        this.lastResponse = lastResponse;
    }

    MvcResult lastResponse() {
        if (lastResponse == null) {
            throw new IllegalStateException("No request was sent in this scenario");
        }
        return lastResponse;
    }
}

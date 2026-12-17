package com.epam_final_project.component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.cucumber.spring.ScenarioScope;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * State of one scenario and the way the steps reach the application: HTTP calls through MockMvc (one client IP
 * per scenario, so login lockouts of one scenario never affect another), the users registered so far, and the
 * workload notifications read from the embedded broker. Registered only in the Cucumber context
 * ({@code @Import}), one per scenario.
 */
@ScenarioScope
public class MainComponentContext {

    static final String WORKLOAD_QUEUE = "trainer.workload.queue";

    /** A user of the scenario: the name used in the feature file and the generated credentials. */
    static final class User {
        final String alias;
        final String firstName;
        final String lastName;
        String username;
        String password;
        String token;

        User(String alias, String firstName, String lastName) {
            this.alias = alias;
            this.firstName = firstName;
            this.lastName = lastName;
        }
    }

    /** A notification read from the queue: its JSON body and its transactionId property. */
    record Notification(JsonNode body, String transactionId) {
        String action() {
            return body.path("actionType").asText();
        }

        String trainer() {
            return body.path("trainerUsername").asText();
        }
    }

    private final MockMvc mockMvc;
    private final JmsTemplate jmsTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, User> users = new HashMap<>();
    private final List<Notification> notifications = new ArrayList<>();
    /** Appended to every last name, so names never clash with users of earlier scenarios (shared database). */
    private final String nameSuffix = randomLetters(6);
    private final String clientIp = "10.%d.%d.%d".formatted(ThreadLocalRandom.current().nextInt(256),
            ThreadLocalRandom.current().nextInt(256), ThreadLocalRandom.current().nextInt(1, 255));
    private MvcResult lastResponse;
    private Long lastTrainingId;

    public MainComponentContext(MockMvc mockMvc, ConnectionFactory connectionFactory) {
        this.mockMvc = mockMvc;
        this.jmsTemplate = new JmsTemplate(connectionFactory);
    }

    // ------------------------------------------------------------------ users

    /** "John Doe" → first name "John", last name "Doe" plus this scenario's suffix. */
    User newUser(String alias) {
        String[] parts = alias.split(" ", 2);
        User user = new User(alias, parts[0], parts.length > 1 ? parts[1] + nameSuffix : nameSuffix);
        users.put(alias, user);
        return user;
    }

    User user(String alias) {
        User user = users.get(alias);
        if (user == null) {
            throw new IllegalStateException("No user \"" + alias + "\" in this scenario");
        }
        return user;
    }

    String nameSuffix() {
        return nameSuffix;
    }

    // ------------------------------------------------------------------ HTTP

    MvcResult perform(MockHttpServletRequestBuilder request, String token) throws Exception {
        request.with(r -> {
            r.setRemoteAddr(clientIp);
            return r;
        });
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        lastResponse = mockMvc.perform(request).andReturn();
        return lastResponse;
    }

    MvcResult lastResponse() {
        if (lastResponse == null) {
            throw new IllegalStateException("No request was sent in this scenario");
        }
        return lastResponse;
    }

    JsonNode lastBody() throws Exception {
        return objectMapper.readTree(lastResponse().getResponse().getContentAsString());
    }

    String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ workload notifications

    /** Empties the workload queue (nothing consumes it in this application). */
    void drainWorkloadQueue() {
        jmsTemplate.setReceiveTimeout(100);
        while (jmsTemplate.receive(WORKLOAD_QUEUE) != null) {
            // published by an earlier scenario
        }
    }

    /**
     * The next notification on the queue, or null after the timeout. Notifications are published after the
     * commit, before the HTTP response is returned, so a short timeout is enough to prove that none was sent.
     */
    Notification nextNotification(long timeoutMillis) throws JMSException, JsonProcessingException {
        jmsTemplate.setReceiveTimeout(timeoutMillis);
        Message message = jmsTemplate.receive(WORKLOAD_QUEUE);
        if (message == null) {
            return null;
        }
        Notification notification = new Notification(objectMapper.readTree(((TextMessage) message).getText()),
                message.getStringProperty("transactionId"));
        notifications.add(notification);
        return notification;
    }

    List<Notification> notifications() {
        return notifications;
    }

    void setLastTrainingId(Long trainingId) {
        this.lastTrainingId = trainingId;
    }

    Long lastTrainingId() {
        return lastTrainingId;
    }

    private static String randomLetters(int length) {
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < length; i++) {
            letters.append((char) ('a' + ThreadLocalRandom.current().nextInt(26)));
        }
        return letters.toString();
    }
}

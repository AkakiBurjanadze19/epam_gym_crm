package com.epam_final_project.messaging;

import com.epam_final_project.domain.WorkloadOutboxEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.jms.DeliveryMode;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import org.apache.activemq.ActiveMQConnectionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jms.JmsException;
import org.springframework.jms.connection.CachingConnectionFactory;
import org.springframework.jms.core.JmsTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The publisher against an embedded ActiveMQ broker, with the converter from {@link WorkloadMessagingConfig}
 * and the app's {@code ObjectMapper} setup (JavaTimeModule, dates as timestamps by default).
 */
class WorkloadMessagePublisherTest {

    private static final String QUEUE = "trainer.workload.queue";

    private CachingConnectionFactory connectionFactory;
    private JmsTemplate jmsTemplate;
    private WorkloadMessagePublisher publisher;

    @BeforeEach
    void setUp() {
        connectionFactory = new CachingConnectionFactory(new ActiveMQConnectionFactory(
                "vm://publisher-" + UUID.randomUUID() + "?broker.persistent=false&broker.useJmx=false"));
        jmsTemplate = new JmsTemplate(connectionFactory);
        jmsTemplate.setMessageConverter(new WorkloadMessagingConfig()
                .jacksonJmsMessageConverter(new ObjectMapper().registerModule(new JavaTimeModule())));
        jmsTemplate.setDeliveryMode(DeliveryMode.PERSISTENT);
        jmsTemplate.setExplicitQosEnabled(true);
        jmsTemplate.setReceiveTimeout(5_000);
        publisher = new WorkloadMessagePublisher(jmsTemplate, QUEUE);
    }

    @AfterEach
    void tearDown() {
        connectionFactory.destroy();
    }

    @Test
    void publish_shouldSendPersistentJsonTextMessageWithTypeIdAndTracingProperties() throws Exception {
        // Arrange
        WorkloadOutboxEvent event = event(7L, "tx-123");

        // Act
        publisher.publish(event);

        // Assert
        Message received = jmsTemplate.receive(QUEUE);
        TextMessage text = assertInstanceOf(TextMessage.class, received);
        assertEquals(DeliveryMode.PERSISTENT, text.getJMSDeliveryMode());
        assertEquals(WorkloadMessagingConfig.WORKLOAD_TYPE_ID,
                text.getStringProperty(WorkloadMessagingConfig.TYPE_ID_PROPERTY), "logical type id, not a class name");
        assertEquals("tx-123", text.getStringProperty(WorkloadMessagePublisher.TRANSACTION_ID_PROPERTY));
        assertEquals(7L, text.getLongProperty(WorkloadMessagePublisher.OUTBOX_EVENT_ID_PROPERTY));

        JsonNode json = new ObjectMapper().readTree(text.getText());
        assertEquals(42L, json.get("trainingId").asLong());
        assertEquals("Jane.Smith", json.get("trainerUsername").asText());
        assertEquals("Jane", json.get("trainerFirstName").asText());
        assertEquals("Smith", json.get("trainerLastName").asText());
        assertTrue(json.get("isActive").asBoolean());
        assertEquals("2024-01-15", json.get("trainingDate").asText(), "ISO date, not a [y,m,d] array");
        assertEquals(60, json.get("trainingDuration").asInt());
        assertEquals("DELETE", json.get("actionType").asText());
        assertEquals(8, json.size(), "exactly the contract fields");
    }

    @Test
    void publish_shouldOmitTransactionId_whenTheEventHasNone() throws Exception {
        publisher.publish(event(8L, null));

        Message received = jmsTemplate.receive(QUEUE);
        assertNotNull(received);
        assertFalse(received.propertyExists(WorkloadMessagePublisher.TRANSACTION_ID_PROPERTY));
        assertEquals(8L, received.getLongProperty(WorkloadMessagePublisher.OUTBOX_EVENT_ID_PROPERTY));
    }

    @Test
    void publish_shouldThrowJmsException_whenBrokerIsUnreachable() {
        // Arrange: nothing listens on this port; fail fast instead of the 30 s default connect timeout
        CachingConnectionFactory unreachable = new CachingConnectionFactory(
                new ActiveMQConnectionFactory("tcp://127.0.0.1:1?connectionTimeout=500"));
        WorkloadMessagePublisher offline = new WorkloadMessagePublisher(new JmsTemplate(unreachable), QUEUE);

        // Act + Assert: a Spring JmsException, which the dispatcher and processor treat as transient
        try {
            assertThrows(JmsException.class, () -> offline.publish(event(9L, null)));
        } finally {
            unreachable.destroy();
        }
    }

    private static WorkloadOutboxEvent event(Long id, String transactionId) {
        return WorkloadOutboxEvent.builder()
                .id(id)
                .trainingId(42L)
                .trainerUsername("Jane.Smith")
                .trainerFirstName("Jane")
                .trainerLastName("Smith")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 15).atStartOfDay())
                .trainingDuration(60)
                .actionType(WorkloadOutboxEvent.ActionType.DELETE)
                .status(WorkloadOutboxEvent.OutboxStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .transactionId(transactionId)
                .build();
    }
}

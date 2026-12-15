package com.epam_final_project.integration;

import com.epam_final_project.domain.WorkloadOutboxEvent;
import com.epam_final_project.messaging.WorkloadMessagePublisher;
import com.epam_final_project.messaging.WorkloadMessagingConfig;
import com.epam_final_project.repository.WorkloadOutboxRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End to end on the producer side, nothing mocked: HTTP request → training + outbox row in one transaction →
 * after commit the Spring-managed {@code JmsTemplate} (Boot auto-configuration, the app's JSON converter, the
 * circuit-breaker proxy) publishes to an embedded ActiveMQ broker, where the test reads the message.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:workload_messaging_it;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.defer-datasource-initialization=true",
        "app.outbox.processor.interval=3600000",
        "spring.jms.template.receive-timeout=5s"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkloadMessagingIntegrationTest {

    private static final String QUEUE = "trainer.workload.queue";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JmsTemplate jmsTemplate;

    @Autowired
    private WorkloadOutboxRepository outboxRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void createAndDeleteTraining_shouldPublishAddThenDeleteJsonMessages() throws Exception {
        // Arrange
        String[] trainee = registerTrainee();
        String token = login(trainee);
        String trainer = registerTrainer();
        mockMvc.perform(put("/api/trainees/" + trainee[0] + "/trainers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[\"" + trainer + "\"]"))
                .andExpect(status().isOk());

        // Act 1: create
        MvcResult created = mockMvc.perform(post("/api/trainings")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"traineeUsername\":\"" + trainee[0] + "\",\"trainerUsername\":\"" + trainer
                                + "\",\"trainingName\":\"Queue\",\"trainingDate\":\"2024-05-10\",\"trainingDuration\":75}"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Transaction-ID"))
                .andReturn();
        String requestTransactionId = created.getResponse().getHeader("X-Transaction-ID");

        // Assert 1: the row is SENT and the broker holds the matching message
        WorkloadOutboxEvent addRow = single(rowsFor(trainer));
        assertEquals(WorkloadOutboxEvent.OutboxStatus.SENT, addRow.getStatus());
        assertEquals(requestTransactionId, addRow.getTransactionId());

        TextMessage add = assertInstanceOf(TextMessage.class, jmsTemplate.receive(QUEUE));
        JsonNode addJson = objectMapper.readTree(add.getText());
        assertEquals(addRow.getTrainingId(), addJson.get("trainingId").asLong());
        assertEquals(trainer, addJson.get("trainerUsername").asText());
        assertEquals("2024-05-10", addJson.get("trainingDate").asText());
        assertEquals(75, addJson.get("trainingDuration").asInt());
        assertEquals("ADD", addJson.get("actionType").asText());
        assertEquals(WorkloadMessagingConfig.WORKLOAD_TYPE_ID,
                add.getStringProperty(WorkloadMessagingConfig.TYPE_ID_PROPERTY));
        assertEquals(requestTransactionId, add.getStringProperty(WorkloadMessagePublisher.TRANSACTION_ID_PROPERTY));
        assertEquals(addRow.getId(), add.getLongProperty(WorkloadMessagePublisher.OUTBOX_EVENT_ID_PROPERTY));

        // Act 2: delete
        mockMvc.perform(delete("/api/trainings/" + addRow.getTrainingId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().is2xxSuccessful());

        // Assert 2
        Message delete = jmsTemplate.receive(QUEUE);
        JsonNode deleteJson = objectMapper.readTree(assertInstanceOf(TextMessage.class, delete).getText());
        assertEquals(addRow.getTrainingId(), deleteJson.get("trainingId").asLong());
        assertEquals("DELETE", deleteJson.get("actionType").asText());
        rowsFor(trainer).forEach(row -> assertEquals(WorkloadOutboxEvent.OutboxStatus.SENT, row.getStatus()));
    }

    // ------------------------------------------------------------- helpers

    private List<WorkloadOutboxEvent> rowsFor(String trainer) {
        return outboxRepository.findAll().stream()
                .filter(e -> e.getTrainerUsername().equals(trainer))
                .sorted(Comparator.comparing(WorkloadOutboxEvent::getId))
                .toList();
    }

    private static WorkloadOutboxEvent single(List<WorkloadOutboxEvent> rows) {
        assertEquals(1, rows.size(), "exactly one outbox row");
        return rows.get(0);
    }

    private static String uniqueLastName() {
        StringBuilder name = new StringBuilder("Jms");
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) {
            name.append((char) ('a' + random.nextInt(26)));
        }
        return name.toString();
    }

    /** @return {username, password} */
    private String[] registerTrainee() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/trainees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Msg\",\"lastName\":\"" + uniqueLastName() + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return new String[]{jsonString(result, "$.username"), jsonString(result, "$.password")};
    }

    private String registerTrainer() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/trainers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Coach\",\"lastName\":\"" + uniqueLastName()
                                + "\",\"specialization\":\"Stretching\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return jsonString(result, "$.username");
    }

    private String login(String[] credentials) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + credentials[0] + "\",\"password\":\"" + credentials[1] + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return jsonString(result, "$.token");
    }

    private static String jsonString(MvcResult result, String path) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), path);
    }
}

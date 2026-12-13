package com.epam_final_project.integration;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Limits of {@code POST /api/trainings} through the real filter chain and a real (H2) database: the trainer
 * must be assigned to the trainee, and duration and date must be within bounds. A rejected request writes
 * neither a training nor an outbox row. Same context configuration as {@link TokenRevocationIntegrationTest},
 * so the context is shared.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        // own in-memory database, so this context can't disturb the schema of other test contexts
        "spring.datasource.url=jdbc:h2:mem:token_revocation_it;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TrainingCreationIntegrationTest {

    private static final String SPECIALIZATION = "Stretching";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String trainee;
    private String traineeToken;
    private String trainer;
    private String trainerToken;

    @BeforeEach
    void setUp() throws Exception {
        // This context lets Hibernate re-create the schema after data.sql ran: seed the trainer's specialization
        jdbcTemplate.update("INSERT INTO training_types (training_type_name) SELECT ? WHERE NOT EXISTS "
                + "(SELECT 1 FROM training_types WHERE training_type_name = ?)", SPECIALIZATION, SPECIALIZATION);
        String[] traineeCredentials = register("/api/trainees",
                "{\"firstName\":\"Lim\",\"lastName\":\"" + uniqueLastName() + "\"}");
        trainee = traineeCredentials[0];
        traineeToken = login(traineeCredentials);
        String[] trainerCredentials = register("/api/trainers", "{\"firstName\":\"Coach\",\"lastName\":\""
                + uniqueLastName() + "\",\"specialization\":\"" + SPECIALIZATION + "\"}");
        trainer = trainerCredentials[0];
        trainerToken = login(trainerCredentials);
    }

    @Test
    void unassignedPair_shouldReturn400_andWriteNothing() throws Exception {
        String message = "Trainer " + trainer + " is not assigned to trainee " + trainee;

        createTraining(traineeToken, LocalDate.now(), 60)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(message));
        createTraining(trainerToken, LocalDate.now(), 60)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(message));

        assertEquals(0, countTrainings());
        assertEquals(0, countOutboxRows());
    }

    @Test
    void assignedPair_shouldReturn200_andWriteOneTrainingAndOneOutboxRow() throws Exception {
        assignTrainers("[\"" + trainer + "\"]");

        createTraining(traineeToken, LocalDate.now(), 60).andExpect(status().isOk());

        assertEquals(1, countTrainings());
        assertEquals(1, countOutboxRows());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 601})
    void durationOutOfRange_shouldReturn400WithFieldError(int duration) throws Exception {
        assignTrainers("[\"" + trainer + "\"]");

        createTraining(traineeToken, LocalDate.now(), duration)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.trainingDuration")
                        .value("Training duration must be between 1 and 600 minutes"));

        assertEquals(0, countOutboxRows());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1999-12-31", "+366"})
    void dateOutOfRange_shouldReturn400WithFieldError(String date) throws Exception {
        assignTrainers("[\"" + trainer + "\"]");

        createTraining(traineeToken, date(date), 60)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.trainingDate")
                        .value("Training date must be between 2000-01-01 and " + LocalDate.now().plusDays(365)));

        assertEquals(0, countOutboxRows());
    }

    @Test
    void boundaryValues_shouldBeAccepted() throws Exception {
        assignTrainers("[\"" + trainer + "\"]");

        createTraining(traineeToken, LocalDate.now(), 1).andExpect(status().isOk());
        createTraining(traineeToken, LocalDate.now(), 600).andExpect(status().isOk());
        createTraining(trainerToken, LocalDate.of(2000, 1, 1), 60).andExpect(status().isOk());
        createTraining(trainerToken, LocalDate.now().plusDays(365), 60).andExpect(status().isOk());

        assertEquals(4, countTrainings());
        assertEquals(4, countOutboxRows());
    }

    @Test
    void unassigningTrainer_shouldKeepExistingTrainings_butBlockNewOnes() throws Exception {
        assignTrainers("[\"" + trainer + "\"]");
        createTraining(traineeToken, LocalDate.now(), 45).andExpect(status().isOk());

        assignTrainers("[]");

        mockMvc.perform(get("/api/trainings/trainee/" + trainee).header("Authorization", "Bearer " + traineeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        createTraining(traineeToken, LocalDate.now(), 45).andExpect(status().isBadRequest());
        // the existing training stays deletable by its trainer (and trainee)
        Integer trainingId = jdbcTemplate.queryForObject("""
                SELECT t.id FROM trainings t JOIN users u ON u.id = t.trainee_id WHERE u.username = ?""",
                Integer.class, trainee);
        mockMvc.perform(delete("/api/trainings/" + trainingId).header("Authorization", "Bearer " + trainerToken))
                .andExpect(status().isOk());
        assertEquals(0, countTrainings());
    }

    // ---------------------------------------------------------------- helpers

    private static LocalDate date(String value) {
        return value.startsWith("+") ? LocalDate.now().plusDays(Long.parseLong(value.substring(1)))
                : LocalDate.parse(value);
    }

    private ResultActions createTraining(String token, LocalDate date, int duration) throws Exception {
        return mockMvc.perform(post("/api/trainings")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"traineeUsername\":\"" + trainee + "\",\"trainerUsername\":\"" + trainer
                        + "\",\"trainingName\":\"Session\",\"trainingDate\":\"" + date
                        + "\",\"trainingDuration\":" + duration + "}"));
    }

    private void assignTrainers(String jsonArray) throws Exception {
        mockMvc.perform(put("/api/trainees/" + trainee + "/trainers")
                        .header("Authorization", "Bearer " + traineeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonArray))
                .andExpect(status().isOk());
    }

    private int countTrainings() {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM trainings t JOIN users u ON u.id = t.trainee_id WHERE u.username = ?""",
                Integer.class, trainee);
    }

    private int countOutboxRows() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM workload_outbox_events WHERE trainer_username = ? AND action_type = 'ADD'",
                Integer.class, trainer);
    }

    private static String uniqueLastName() {
        // letters only: the username is First.Last
        StringBuilder name = new StringBuilder("Lim");
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) {
            name.append((char) ('a' + random.nextInt(26)));
        }
        return name.toString();
    }

    /** @return {username, password} */
    private String[] register(String path, String body) throws Exception {
        MvcResult result = mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return new String[]{jsonString(result, "$.username"), jsonString(result, "$.password")};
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

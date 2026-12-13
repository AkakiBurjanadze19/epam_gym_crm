package com.epam_final_project.integration;

import com.epam_final_project.client.WorkloadServiceClient;
import com.epam_final_project.domain.WorkloadOutboxEvent;
import com.epam_final_project.dto.training.request.CreateTrainingRequestDto;
import com.epam_final_project.dto.training.workload.TrainerWorkloadRequestDto;
import com.epam_final_project.exception.WorkloadServiceException;
import com.epam_final_project.repository.WorkloadOutboxRepository;
import com.epam_final_project.scheduler.WorkloadOutboxProcessor;
import com.epam_final_project.service.TrainingService;
import com.jayway.jsonpath.JsonPath;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Transactional outbox against a real (H2) database and the real security filter chain. Only the
 * HTTP side ({@link WorkloadServiceClient}) is mocked: transactions, commits and rollbacks are real.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:workload_outbox_it;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        // seed the training types after Hibernate created the schema (trainers need a specialization)
        "spring.jpa.defer-datasource-initialization=true",
        // keep the scheduled processor out of the way: tests call it explicitly
        "app.outbox.processor.interval=3600000"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkloadOutboxIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WorkloadOutboxRepository outboxRepository;

    @Autowired
    private WorkloadOutboxProcessor processor;

    @Autowired
    private TrainingService trainingService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private WorkloadServiceClient workloadServiceClient;

    private String trainee;
    private String traineeToken;
    private String trainer;

    @BeforeEach
    void setUp() throws Exception {
        String[] traineeCredentials = registerTrainee();
        trainee = traineeCredentials[0];
        traineeToken = login(traineeCredentials);
        trainer = registerTrainer();
        // a training needs the trainer to be assigned to the trainee
        assignTrainers("[\"" + trainer + "\"]").andExpect(status().isOk());
    }

    // ------------------------------------------------------------- immediate delivery

    @Test
    void createTraining_shouldWriteOneOutboxRow_andDeliverItAfterCommit() throws Exception {
        List<String> observations = new ArrayList<>();
        doAnswer(invocation -> {
            TrainerWorkloadRequestDto request = invocation.getArgument(0);
            // Called outside any transaction, and the training is already committed (visible
            // from another connection)
            observations.add("tx active: " + TransactionSynchronizationManager.isActualTransactionActive());
            observations.add("training committed: " + countTrainings(request.trainingId()));
            return null;
        }).when(workloadServiceClient).sendWorkloadData(any());

        createTraining(LocalDate.of(2024, 1, 15), 60).andExpect(status().isOk());

        List<WorkloadOutboxEvent> rows = outboxRowsFor(trainer);
        assertEquals(1, rows.size());
        WorkloadOutboxEvent row = rows.get(0);
        assertEquals(WorkloadOutboxEvent.ActionType.ADD, row.getActionType());
        assertEquals(WorkloadOutboxEvent.OutboxStatus.SENT, row.getStatus());
        assertEquals(0, row.getRetryCount());
        assertNotNull(row.getSentAt());
        assertEquals(1, countTrainings(row.getTrainingId()));
        verify(workloadServiceClient, times(1)).sendWorkloadData(argThatTraining(row.getTrainingId()));
        verify(workloadServiceClient, never()).deliver(any());
        assertEquals(List.of("tx active: false", "training committed: 1"), observations);
    }

    @Test
    void createTraining_shouldNeitherDeliverNorKeepARow_whenTheTransactionRollsBack() {
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                trainee, trainer, "Rolled back", LocalDate.of(2024, 1, 16), 45);

        RuntimeException forced = assertThrows(RuntimeException.class, () ->
                transactionTemplate.executeWithoutResult(status -> {
                    trainingService.createTraining(request, trainee);
                    // the outbox row has been written in this transaction by now
                    assertEquals(1, outboxRowsFor(trainer).size());
                    throw new IllegalStateException("forced failure after the outbox write");
                }));

        assertEquals("forced failure after the outbox write", forced.getMessage());
        assertTrue(outboxRowsFor(trainer).isEmpty());
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM trainings t JOIN users u ON u.id = t.trainer_id WHERE u.username = ?",
                Integer.class, trainer));
        verifyNoInteractions(workloadServiceClient);
    }

    @Test
    void transientDeliveryFailure_shouldLeaveRowPendingForTheProcessor() throws Exception {
        doThrow(new WorkloadServiceException("Workload service returned 503 SERVICE_UNAVAILABLE", 503, null))
                .when(workloadServiceClient).sendWorkloadData(any());
        LocalDateTime before = LocalDateTime.now();

        createTraining(LocalDate.of(2024, 1, 17), 30).andExpect(status().isOk());

        WorkloadOutboxEvent row = single(outboxRowsFor(trainer));
        assertEquals(WorkloadOutboxEvent.OutboxStatus.PENDING, row.getStatus());
        assertEquals(0, row.getRetryCount(), "the immediate attempt is not a processor retry");
        assertTrue(row.getErrorMessage().contains("503"));
        // not due for the processor before one interval has passed
        assertTrue(row.getNextAttemptAt().isAfter(before.plusMinutes(59)));
        assertEquals(1, countTrainings(row.getTrainingId()), "the training is saved anyway");
    }

    @Test
    void permanentDeliveryFailure_shouldMarkRowFailedImmediately() throws Exception {
        doThrow(new WorkloadServiceException("Workload service returned 400 BAD_REQUEST", 400, null))
                .when(workloadServiceClient).sendWorkloadData(any());

        createTraining(LocalDate.of(2024, 1, 18), 30).andExpect(status().isOk());

        WorkloadOutboxEvent row = single(outboxRowsFor(trainer));
        assertEquals(WorkloadOutboxEvent.OutboxStatus.FAILED, row.getStatus());
        assertTrue(row.getErrorMessage().startsWith("Rejected by workload service"));
    }

    @Test
    void openCircuit_shouldSkipDeliveryAndLeaveRowPending() throws Exception {
        doThrow(CallNotPermittedException.createCallNotPermittedException(CircuitBreaker.ofDefaults("workloadService")))
                .when(workloadServiceClient).sendWorkloadData(any());

        createTraining(LocalDate.of(2024, 1, 19), 30).andExpect(status().isOk());

        WorkloadOutboxEvent row = single(outboxRowsFor(trainer));
        assertEquals(WorkloadOutboxEvent.OutboxStatus.PENDING, row.getStatus());
        assertEquals(0, row.getRetryCount());
        assertNull(row.getErrorMessage());
    }

    // ------------------------------------------------------------- processor

    @Test
    void processor_failureOnALaterEvent_shouldNotUndoEarlierSentEvents() {
        Long first = savePendingDueEvent(101L);
        Long second = savePendingDueEvent(102L);
        Long third = savePendingDueEvent(103L);
        List<String> observations = new ArrayList<>();
        doAnswer(invocation -> {
            TrainerWorkloadRequestDto request = invocation.getArgument(0);
            if (request.trainingId() == 103L) {
                // the earlier updates are already committed while the batch is still running
                observations.add("tx active: " + TransactionSynchronizationManager.isActualTransactionActive());
                observations.add("committed SENT: " + jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM workload_outbox_events WHERE id IN (?, ?) AND status = 'SENT'",
                        Integer.class, first, second));
                throw new WorkloadServiceException("Workload service returned 500", 500, null);
            }
            return null;
        }).when(workloadServiceClient).deliver(any());

        processor.processPendingEvents();

        assertEquals(WorkloadOutboxEvent.OutboxStatus.SENT, reload(first).getStatus());
        assertEquals(WorkloadOutboxEvent.OutboxStatus.SENT, reload(second).getStatus());
        WorkloadOutboxEvent failed = reload(third);
        assertEquals(WorkloadOutboxEvent.OutboxStatus.PENDING, failed.getStatus());
        assertEquals(1, failed.getRetryCount());
        assertEquals(List.of("tx active: false", "committed SENT: 2"), observations);
        verify(workloadServiceClient, never()).sendWorkloadData(any());
    }

    @Test
    void processor_permanentRejection_shouldMarkEventFailed() {
        Long id = savePendingDueEvent(201L);
        doThrow(new WorkloadServiceException("Workload service returned 422", 422, null))
                .when(workloadServiceClient).deliver(any());

        processor.processPendingEvents();

        WorkloadOutboxEvent row = reload(id);
        assertEquals(WorkloadOutboxEvent.OutboxStatus.FAILED, row.getStatus());
        assertTrue(row.getErrorMessage().startsWith("Rejected by workload service"));
    }

    // ------------------------------------------------------------- trainee deletion

    @Test
    void deleteTrainee_withAssignedTrainerAndTrainings_shouldUnlinkAndQueueOneDeletePerTraining() throws Exception {
        String otherTrainer = registerTrainer();
        assignTrainers("[\"" + trainer + "\",\"" + otherTrainer + "\"]").andExpect(status().isOk());
        createTraining(LocalDate.of(2024, 2, 1), 60).andExpect(status().isOk());
        createTraining(LocalDate.of(2024, 2, 2), 45).andExpect(status().isOk());
        List<Long> trainingIds = outboxRowsFor(trainer).stream().map(WorkloadOutboxEvent::getTrainingId).toList();
        assertEquals(2, trainingIds.size());
        assertEquals(2, countTrainerTraineeLinks());
        clearInvocations(workloadServiceClient);

        mockMvc.perform(delete("/api/trainees/" + trainee).header("Authorization", "Bearer " + traineeToken))
                .andExpect(status().isOk());

        assertEquals(0, countTrainerTraineeLinks());
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE username = ?", Integer.class, trainee));
        trainingIds.forEach(id -> assertEquals(0, countTrainings(id)));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE username = ?", Integer.class, trainer), "trainer is kept");

        List<WorkloadOutboxEvent> deletes = outboxRowsFor(trainer).stream()
                .filter(e -> e.getActionType() == WorkloadOutboxEvent.ActionType.DELETE)
                .toList();
        assertEquals(trainingIds, deletes.stream().map(WorkloadOutboxEvent::getTrainingId).sorted().toList());
        deletes.forEach(e -> assertEquals(WorkloadOutboxEvent.OutboxStatus.SENT, e.getStatus()));
        verify(workloadServiceClient, times(2)).sendWorkloadData(any());
    }

    @Test
    void assignUnknownTrainer_shouldReturn404() throws Exception {
        assignTrainers("[\"" + trainer + "\",\"No.Such.Trainer\"]")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Trainer not found: No.Such.Trainer"));
        assertEquals(1, countTrainerTraineeLinks(), "the existing assignment is kept");
    }

    // ------------------------------------------------------------- helpers

    private org.springframework.test.web.servlet.ResultActions createTraining(LocalDate date, int duration)
            throws Exception {
        return mockMvc.perform(post("/api/trainings")
                .header("Authorization", "Bearer " + traineeToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"traineeUsername\":\"" + trainee + "\",\"trainerUsername\":\"" + trainer
                        + "\",\"trainingName\":\"Session\",\"trainingDate\":\"" + date
                        + "\",\"trainingDuration\":" + duration + "}"));
    }

    private org.springframework.test.web.servlet.ResultActions assignTrainers(String jsonArray) throws Exception {
        return mockMvc.perform(put("/api/trainees/" + trainee + "/trainers")
                .header("Authorization", "Bearer " + traineeToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonArray));
    }

    private Long savePendingDueEvent(long trainingId) {
        WorkloadOutboxEvent event = WorkloadOutboxEvent.builder()
                .trainingId(trainingId)
                .trainerUsername(trainer)
                .trainerFirstName("Outbox")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 3, 1).atStartOfDay())
                .trainingDuration(30)
                .actionType(WorkloadOutboxEvent.ActionType.ADD)
                .status(WorkloadOutboxEvent.OutboxStatus.PENDING)
                .nextAttemptAt(LocalDateTime.now().minusSeconds(1))
                .build();
        return outboxRepository.save(event).getId();
    }

    private List<WorkloadOutboxEvent> outboxRowsFor(String trainerUsername) {
        return outboxRepository.findAll().stream()
                .filter(e -> e.getTrainerUsername().equals(trainerUsername))
                .sorted(Comparator.comparing(WorkloadOutboxEvent::getId))
                .toList();
    }

    private WorkloadOutboxEvent reload(Long id) {
        return outboxRepository.findById(id).orElseThrow();
    }

    private static WorkloadOutboxEvent single(List<WorkloadOutboxEvent> rows) {
        assertEquals(1, rows.size(), "exactly one outbox row");
        return rows.get(0);
    }

    private int countTrainings(Long trainingId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM trainings WHERE id = ?", Integer.class, trainingId);
    }

    private int countTrainerTraineeLinks() {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM trainer_trainee tt JOIN users u ON u.id = tt.trainee_id
                WHERE u.username = ?""", Integer.class, trainee);
    }

    private static TrainerWorkloadRequestDto argThatTraining(Long trainingId) {
        return argThat(request -> trainingId.equals(request.trainingId())
                && request.actionType() == TrainerWorkloadRequestDto.ActionType.ADD);
    }

    private static String uniqueLastName() {
        // letters only: the username is First.Last
        StringBuilder name = new StringBuilder("Box");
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
                        .content("{\"firstName\":\"Out\",\"lastName\":\"" + uniqueLastName() + "\"}"))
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

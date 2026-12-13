package com.epam_final_project.trainerworkload.service;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto.ActionType;
import com.epam_final_project.trainerworkload.model.TrainerWorkload;
import com.epam_final_project.trainerworkload.repository.TrainerWorkloadRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

/**
 * Two notifications for the same training processed at the same time, against the real (H2) database through the
 * service bean: transactions, the unique index on {@code training_id} and the retry are all real.
 *
 * <p>The "forced" tests make both threads read the (missing) row before either writes, so every round takes the
 * conflict path: both insert, the database admits one, the other is retried and resolves against the committed row.
 * The "free" tests start both threads on a latch with no further help, many times over.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "app.jwt.secret=test-secret-key-for-testing-purposes-only-32-chars-min",
        "app.jwt.service-password=unused",
        // own in-memory database, so this context can't disturb the schema of other test contexts
        "spring.datasource.url=jdbc:h2:mem:workload_concurrency;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.show-sql=false",
        "logging.level.com.epam_final_project.trainerworkload=INFO"
})
class TrainerWorkloadConcurrencyTest {

    private static final int FORCED_ROUNDS = 20;
    private static final int FREE_ROUNDS = 100;
    private static final AtomicLong TRAINING_IDS = new AtomicLong(1_000);

    @Autowired
    private TrainerWorkloadService service;

    @SpyBean
    private TrainerWorkloadRepository repository;

    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    @Test
    void addAndDelete_forcedConflict_shouldBothSucceed_andLeaveTheTrainingDeleted() throws Exception {
        for (int round = 0; round < FORCED_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            runForcingBothReadsFirst(id, ActionType.ADD, ActionType.DELETE);
            assertTrainingState(id, true);
        }
    }

    @Test
    void duplicateAdds_forcedConflict_shouldBothSucceed_andCountOnce() throws Exception {
        for (int round = 0; round < FORCED_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            runForcingBothReadsFirst(id, ActionType.ADD, ActionType.ADD);
            assertTrainingState(id, false);
        }
    }

    @Test
    void duplicateDeletes_forcedConflict_shouldBothSucceed() throws Exception {
        for (int round = 0; round < FORCED_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            runForcingBothReadsFirst(id, ActionType.DELETE, ActionType.DELETE);
            assertTrainingState(id, true);
        }
    }

    @Test
    void addAndDelete_free_shouldAlwaysLeaveTheTrainingDeleted() throws Exception {
        for (int round = 0; round < FREE_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            runConcurrently(id, ActionType.ADD, ActionType.DELETE);
            assertTrainingState(id, true);
        }
    }

    @Test
    void duplicateAdds_free_shouldAlwaysCountOnce() throws Exception {
        for (int round = 0; round < FREE_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            runConcurrently(id, ActionType.ADD, ActionType.ADD);
            assertTrainingState(id, false);
        }
    }

    @Test
    void deleteOfARecordedTraining_racingAnAddRedelivery_shouldLeaveItDeleted() throws Exception {
        for (int round = 0; round < FREE_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            service.processWorkload(request(id, ActionType.ADD));
            runConcurrently(id, ActionType.ADD, ActionType.DELETE);
            assertTrainingState(id, true);
        }
    }

    /** Each thread's first read of the training's row waits until the other thread has read it too. */
    private void runForcingBothReadsFirst(long id, ActionType first, ActionType second) throws Exception {
        // the spy of a JDK-proxy repository forwards every call to the real bean through its default answer
        Answer<?> realMethod = Mockito.mockingDetails(repository).getMockCreationSettings().getDefaultAnswer();
        CyclicBarrier bothRead = new CyclicBarrier(2);
        Set<Thread> readOnce = ConcurrentHashMap.newKeySet();
        doAnswer(invocation -> {
            Object row = realMethod.answer(invocation);
            if (readOnce.add(Thread.currentThread())) {
                bothRead.await(10, TimeUnit.SECONDS);
            }
            return row;
        }).when(repository).findByTrainingId(any());
        try {
            runConcurrently(id, first, second);
        } finally {
            doAnswer(realMethod).when(repository).findByTrainingId(any());
        }
    }

    /** Both calls start together; both must return normally (no exception means 200 at the controller). */
    private void runConcurrently(long id, ActionType first, ActionType second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> calls = List.of(
                pool.submit(() -> {
                    start.await();
                    service.processWorkload(request(id, first));
                    return null;
                }),
                pool.submit(() -> {
                    start.await();
                    service.processWorkload(request(id, second));
                    return null;
                }));
        start.countDown();
        for (Future<?> call : calls) {
            call.get(30, TimeUnit.SECONDS);
        }
    }

    private void assertTrainingState(long id, boolean deleted) {
        List<TrainerWorkload> rows = repository.findByTrainerUsername(trainer(id));
        assertEquals(1, rows.size(), "exactly one row for training " + id);
        assertEquals(id, rows.get(0).getTrainingId());
        assertEquals(deleted, rows.get(0).isDeleted(), "deleted flag of training " + id);
        int counted = service.getTrainerMonthlySummaryForYear(trainer(id), 2024).yearlySummaries().get(0)
                .monthlySummaries().stream().mapToInt(m -> m.trainingSummaryDuration()).sum();
        assertEquals(deleted ? 0 : 60, counted, "summary of training " + id);
        assertTrue(rows.get(0).getUpdatedAt() != null);
    }

    /** One trainer per training, so each round's summary is about that training alone. */
    private static String trainer(long trainingId) {
        return "race.trainer" + trainingId;
    }

    private static TrainerWorkloadRequestDto request(long trainingId, ActionType action) {
        return new TrainerWorkloadRequestDto(trainingId, trainer(trainingId), "Race", "Trainer", true,
                LocalDate.of(2024, 3, 10), 60, action);
    }
}

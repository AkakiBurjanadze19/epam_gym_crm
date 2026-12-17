package com.epam_final_project.trainerworkload.service;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto.ActionType;
import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;
import com.epam_final_project.trainerworkload.model.TrainingAction;
import com.epam_final_project.trainerworkload.repository.TrainerTrainingSummaryRepository;
import com.epam_final_project.trainerworkload.support.WithMongoContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
 * Notifications for the same trainer processed at the same time, against a real MongoDB through the service bean:
 * the unique username index, the version check of {@code updateByUsername} and the retry are all real.
 *
 * <p>The "forced" tests make both threads read the trainer's document before either writes, so every round takes
 * the conflict path: both write, MongoDB admits one, the other re-reads and re-applies its notification. The
 * "free" tests start the threads on a latch with no further help, many times over.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "app.jwt.secret=test-secret-key-for-testing-purposes-only-32-chars-min",
        "app.jwt.service-password=unused",
        "logging.level.com.epam_final_project.trainerworkload=INFO",
        // the many-consumers test makes 8 threads fight over one document; in production a notification that
        // keeps losing is redelivered by ActiveMQ instead
        "app.workload.max-update-attempts=200"
})
@WithMongoContainer
class TrainerWorkloadConcurrencyTest {

    private static final int FORCED_ROUNDS = 20;
    private static final int FREE_ROUNDS = 100;
    private static final AtomicLong TRAINING_IDS = new AtomicLong(1_000);

    @Autowired
    private TrainerWorkloadService service;

    @SpyBean
    private TrainerTrainingSummaryRepository repository;

    private final ExecutorService pool = Executors.newFixedThreadPool(8);

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    @Test
    void addAndDelete_forcedConflict_shouldBothSucceed_andLeaveTheTrainingDeleted() throws Exception {
        for (int round = 0; round < FORCED_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            runForcingBothReadsFirst(id, ActionType.ADD, ActionType.DELETE);
            assertTrainingState(id, TrainingAction.DELETE);
        }
    }

    @Test
    void duplicateAdds_forcedConflict_shouldBothSucceed_andCountOnce() throws Exception {
        for (int round = 0; round < FORCED_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            runForcingBothReadsFirst(id, ActionType.ADD, ActionType.ADD);
            assertTrainingState(id, TrainingAction.ADD);
        }
    }

    @Test
    void duplicateDeletes_forcedConflict_shouldBothSucceed() throws Exception {
        for (int round = 0; round < FORCED_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            runForcingBothReadsFirst(id, ActionType.DELETE, ActionType.DELETE);
            assertTrainingState(id, TrainingAction.DELETE);
        }
    }

    @Test
    void addsOfTwoTrainings_forcedConflictOnAnExistingDocument_shouldBothBeCounted() throws Exception {
        for (int round = 0; round < FORCED_ROUNDS; round++) {
            long existing = TRAINING_IDS.incrementAndGet();
            String trainer = trainer(existing);
            service.processWorkload(request(existing, trainer, ActionType.ADD));
            long first = TRAINING_IDS.incrementAndGet();
            long second = TRAINING_IDS.incrementAndGet();

            forcingBothReadsFirst(() -> runConcurrently(
                    request(first, trainer, ActionType.ADD), request(second, trainer, ActionType.ADD)));

            TrainerTrainingSummary document = repository.findByTrainerUsername(trainer).orElseThrow();
            assertEquals(3, document.getTrainings().size());
            assertEquals(180, document.durationOf(2024, 3), "all three trainings counted, round " + round);
            assertEquals(2, document.getVersion(), "created once, then one update per training");
        }
    }

    @Test
    void addAndDelete_free_shouldAlwaysLeaveTheTrainingDeleted() throws Exception {
        for (int round = 0; round < FREE_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            runConcurrently(request(id, ActionType.ADD), request(id, ActionType.DELETE));
            assertTrainingState(id, TrainingAction.DELETE);
        }
    }

    @Test
    void duplicateAdds_free_shouldAlwaysCountOnce() throws Exception {
        for (int round = 0; round < FREE_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            runConcurrently(request(id, ActionType.ADD), request(id, ActionType.ADD));
            assertTrainingState(id, TrainingAction.ADD);
        }
    }

    @Test
    void deleteOfARecordedTraining_racingAnAddRedelivery_shouldLeaveItDeleted() throws Exception {
        for (int round = 0; round < FREE_ROUNDS; round++) {
            long id = TRAINING_IDS.incrementAndGet();
            service.processWorkload(request(id, ActionType.ADD));
            runConcurrently(request(id, ActionType.ADD), request(id, ActionType.DELETE));
            assertTrainingState(id, TrainingAction.DELETE);
        }
    }

    @Test
    void manyConsumers_addingDifferentTrainingsOfOneTrainer_shouldCountEveryTrainingExactlyOnce() throws Exception {
        String trainer = "busy.trainer";
        List<TrainerWorkloadRequestDto> requests = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            long id = TRAINING_IDS.incrementAndGet();
            // spread over two years and several months; every ADD delivered twice
            LocalDate date = LocalDate.of(2023 + i % 2, 1 + (i / 2) % 6, 10);
            TrainerWorkloadRequestDto add = new TrainerWorkloadRequestDto(id, trainer, "Busy", "Trainer", true, date,
                    10, ActionType.ADD);
            requests.add(add);
            requests.add(add);
        }

        runConcurrently(requests.toArray(TrainerWorkloadRequestDto[]::new));

        TrainerTrainingSummary document = repository.findByTrainerUsername(trainer).orElseThrow();
        assertEquals(200, document.getTrainings().size());
        int total = document.getYears().stream()
                .flatMap(y -> y.getMonths().stream())
                .mapToInt(m -> m.getTrainingsSummaryDuration())
                .sum();
        assertEquals(2000, total, "200 trainings of 10 min, each counted once");
        assertEquals(2, document.getYears().size());
        document.getYears().forEach(y -> assertEquals(6, y.getMonths().size()));
        // 200 x (100 per year / 6 months): months 1-4 get 17 trainings, 5-6 get 16 in each year
        assertEquals(170, document.durationOf(2023, 1));
        assertEquals(160, document.durationOf(2024, 6));
    }

    /** Each thread's first read of the trainer's document waits until the other thread has read it too. */
    private void runForcingBothReadsFirst(long id, ActionType first, ActionType second) throws Exception {
        forcingBothReadsFirst(() -> runConcurrently(request(id, first), request(id, second)));
    }

    private void forcingBothReadsFirst(ThrowingRunnable action) throws Exception {
        // the spy of a JDK-proxy repository forwards every call to the real bean through its default answer
        Answer<?> realMethod = Mockito.mockingDetails(repository).getMockCreationSettings().getDefaultAnswer();
        CyclicBarrier bothRead = new CyclicBarrier(2);
        Set<Thread> readOnce = ConcurrentHashMap.newKeySet();
        doAnswer(invocation -> {
            Object document = realMethod.answer(invocation);
            if (readOnce.add(Thread.currentThread())) {
                bothRead.await(10, TimeUnit.SECONDS);
            }
            return document;
        }).when(repository).findByTrainerUsername(any());
        try {
            action.run();
        } finally {
            doAnswer(realMethod).when(repository).findByTrainerUsername(any());
        }
    }

    /** All calls start together; all must return normally (no exception means the message is acknowledged). */
    private void runConcurrently(TrainerWorkloadRequestDto... requests) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> calls = new ArrayList<>();
        for (TrainerWorkloadRequestDto request : requests) {
            calls.add(pool.submit(() -> {
                start.await();
                service.processWorkload(request);
                return null;
            }));
        }
        start.countDown();
        for (Future<?> call : calls) {
            call.get(60, TimeUnit.SECONDS);
        }
    }

    private void assertTrainingState(long id, TrainingAction expected) {
        TrainerTrainingSummary document = repository.findByTrainerUsername(trainer(id)).orElseThrow();
        assertEquals(Map.of(Long.toString(id), expected), document.getTrainings(), "training " + id);
        int counted = service.getTrainerMonthlySummaryForYear(trainer(id), 2024).yearlySummaries().get(0)
                .monthlySummaries().stream().mapToInt(m -> m.trainingSummaryDuration()).sum();
        assertEquals(expected == TrainingAction.ADD ? 60 : 0, counted, "summary of training " + id);
        assertTrue(expected == TrainingAction.ADD || document.getYears().isEmpty(), "no empty month or year left");
    }

    /** One trainer per training, so each round's summary is about that training alone. */
    private static String trainer(long trainingId) {
        return "race.trainer" + trainingId;
    }

    private static TrainerWorkloadRequestDto request(long trainingId, ActionType action) {
        return request(trainingId, trainer(trainingId), action);
    }

    private static TrainerWorkloadRequestDto request(long trainingId, String trainer, ActionType action) {
        return new TrainerWorkloadRequestDto(trainingId, trainer, "Race", "Trainer", true,
                LocalDate.of(2024, 3, 10), 60, action);
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}

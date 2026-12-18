package com.epam_final_project.trainerworkload.messaging;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.dto.response.TrainerMonthlySummaryResponseDto;
import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;
import com.epam_final_project.trainerworkload.model.TrainingAction;
import com.epam_final_project.trainerworkload.repository.TrainerTrainingSummaryRepository;
import com.epam_final_project.trainerworkload.service.TrainerWorkloadService;
import com.epam_final_project.trainerworkload.service.impl.TrainerWorkloadServiceImpl;
import com.epam_final_project.trainerworkload.support.WithMongoContainer;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.jms.BytesMessage;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.transaction.CannotCreateTransactionException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The workload queue end to end against an embedded ActiveMQ broker: Spring's listener container, the
 * transacted session, ActiveMQ redelivery, the dead letter queue and several concurrent consumers.
 * Messages are sent the way the main app sends them (JSON text, {@code _type=trainerWorkload}); results are read
 * from the trainer documents in a real MongoDB (Testcontainers).
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "app.jwt.secret=test-secret-key-for-testing-purposes-only-32-chars-min",
        "app.jwt.service-password=unused",
        "logging.level.com.epam_final_project.trainerworkload=INFO",
        // four competing consumers in this instance
        "spring.jms.listener.min-concurrency=4",
        "spring.jms.listener.max-concurrency=4",
        "spring.jms.template.receive-timeout=10s"
})
@WithMongoContainer
@ExtendWith(OutputCaptureExtension.class)
class WorkloadMessageListenerIntegrationTest {

    private static final String QUEUE = "trainer.workload.queue";
    private static final String DLQ = "trainer.workload.dlq";
    private static final Duration WAIT = Duration.ofSeconds(15);

    @Autowired
    private JmsTemplate jmsTemplate;

    @Autowired
    private TrainerTrainingSummaryRepository repository;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private WorkloadJmsProperties properties;

    @Autowired
    private FaultInjectingWorkloadService workloadService;

    @BeforeEach
    void drainDeadLetterQueue() {
        jmsTemplate.setReceiveTimeout(200);
        while (jmsTemplate.receive(DLQ) != null) {
            // leftovers of another test
        }
        jmsTemplate.setReceiveTimeout(10_000);
    }

    // ------------------------------------------------------------- valid messages

    @Test
    void validMessages_shouldBeProcessed_andRedeliveriesOfThemBeHarmless() {
        String trainer = "msg.trainer";
        // two trainings on one day, a duplicate ADD, then a DELETE of the first one and its redelivery
        send(json(1001, trainer, "2024-05-10", 30, "ADD"));
        send(json(1002, trainer, "2024-05-10", 45, "ADD"));
        send(json(1002, trainer, "2024-05-10", 45, "ADD"));
        awaitRecorded(trainer, 1001L, 1002L);
        send(json(1001, trainer, "2024-05-10", 30, "DELETE"));
        send(json(1001, trainer, "2024-05-10", 30, "DELETE"));

        await().atMost(WAIT).until(() -> action(trainer, 1001L).filter(TrainingAction.DELETE::equals).isPresent());
        await().atMost(WAIT).until(() -> workloadService.attempts(1001L) == 3 && workloadService.attempts(1002L) == 2);
        assertEquals(45, monthTotal(trainer, 2024, 5));
        TrainerTrainingSummary document = repository.findByTrainerUsername(trainer).orElseThrow();
        assertEquals(Map.of("1001", TrainingAction.DELETE, "1002", TrainingAction.ADD), document.getTrainings());
        assertEquals("First", document.getTrainerFirstName());
        assertEquals("Last", document.getTrainerLastName());
        assertTrue(document.getTrainerStatus());
    }

    @Test
    void unknownFields_andBytesMessages_shouldBeAccepted() {
        send(json(1101, "tolerant.trainer", "2024-07-01", 45, "ADD")
                .replace("}", ",\"fieldAddedLater\":\"x\",\"nested\":{\"a\":1}}"));
        byte[] bytes = json(1102, "tolerant.trainer", "2024-07-01", 15, "ADD").getBytes(StandardCharsets.UTF_8);
        jmsTemplate.convertAndSend(QUEUE, bytes, m -> {
            m.setStringProperty("_type", "trainerWorkload");
            return m;
        });

        awaitRecorded("tolerant.trainer", 1101L, 1102L);
        assertEquals(60, monthTotal("tolerant.trainer", 2024, 7));
    }

    // ------------------------------------------------------------- invalid messages: straight to the DLQ

    @Test
    void malformedJson_shouldGoToTheDlqAtOnce_withTheOriginalBodyAndTheReason() throws JMSException {
        String body = "{\"trainingId\": 1201, \"trainerUsername\":";
        jmsTemplate.convertAndSend(QUEUE, body, m -> {
            m.setStringProperty("_type", "trainerWorkload");
            m.setStringProperty("transactionId", "tx-malformed");
            return m;
        });

        TextMessage dead = assertInstanceOf(TextMessage.class, jmsTemplate.receive(DLQ));
        assertEquals(body, dead.getText(), "body kept unchanged so it can be fixed and re-sent");
        assertEquals("MALFORMED_JSON", dead.getStringProperty(DeadLetterPublisher.DLQ_REASON));
        assertTrue(dead.getStringProperty(DeadLetterPublisher.DLQ_ERROR).startsWith("Body is not a valid workload JSON"));
        assertEquals(QUEUE, dead.getStringProperty(DeadLetterPublisher.DLQ_ORIGINAL_DESTINATION));
        assertNotNull(dead.getStringProperty(DeadLetterPublisher.DLQ_ORIGINAL_MESSAGE_ID));
        assertNotNull(dead.getStringProperty(DeadLetterPublisher.DLQ_FAILED_AT));
        assertEquals(1, dead.getIntProperty(DeadLetterPublisher.DLQ_DELIVERY_COUNT), "no redelivery for invalid input");
        assertEquals("trainerWorkload", dead.getStringProperty("_type"));
        assertEquals("tx-malformed", dead.getStringProperty("transactionId"));
        assertFalse(recordedAnywhere(1201L));
        assertEquals(1.0, deadLettered("MALFORMED_JSON"), 0.0);
    }

    @Test
    void validationFailure_shouldGoToTheDlq_listingTheFields() throws JMSException {
        send("""
                {"trainingId":1301,"trainerUsername":"","trainerFirstName":"A","trainerLastName":"B",
                 "isActive":true,"trainingDate":"2024-01-15","trainingDuration":-5,"actionType":"ADD"}""");

        Message dead = jmsTemplate.receive(DLQ);
        assertNotNull(dead);
        assertEquals("VALIDATION_FAILED", dead.getStringProperty(DeadLetterPublisher.DLQ_REASON));
        assertEquals("trainerUsername: Trainer username is required; trainingDuration: Training duration must be positive",
                dead.getStringProperty(DeadLetterPublisher.DLQ_ERROR));
        assertFalse(recordedAnywhere(1301L));
    }

    @Test
    void otherMessageType_andNonTextPayload_shouldGoToTheDlq() throws JMSException {
        jmsTemplate.convertAndSend(QUEUE, json(1401, "x.trainer", "2024-01-15", 30, "ADD"), m -> {
            m.setStringProperty("_type", "invoice");
            return m;
        });
        assertEquals("UNKNOWN_TYPE", jmsTemplate.receive(DLQ).getStringProperty(DeadLetterPublisher.DLQ_REASON));

        jmsTemplate.convertAndSend(QUEUE, Map.of("trainingId", 1402L));
        assertEquals("UNSUPPORTED_PAYLOAD", jmsTemplate.receive(DLQ).getStringProperty(DeadLetterPublisher.DLQ_REASON));
    }

    @Test
    void deadLetteredBytes_shouldStayBytes() throws JMSException {
        byte[] garbage = {(byte) 0xC3, 0x28, '{'};
        jmsTemplate.convertAndSend(QUEUE, garbage);

        BytesMessage dead = assertInstanceOf(BytesMessage.class, jmsTemplate.receive(DLQ));
        byte[] body = new byte[(int) dead.getBodyLength()];
        dead.readBytes(body);
        assertArrayEquals(garbage, body);
        assertEquals("MALFORMED_JSON", dead.getStringProperty(DeadLetterPublisher.DLQ_REASON));
    }

    // ------------------------------------------------------------- processing failures: redelivery, then DLQ

    @Test
    void transientFailure_shouldBeRedelivered_andThenProcessed() {
        workloadService.failTimes(1501L, 2);
        double redeliveredBefore = meterRegistry.counter("workload.messages.redelivered").count();

        send(json(1501, "flaky.trainer", "2024-03-03", 50, "ADD"));

        awaitRecorded("flaky.trainer", 1501L);
        assertEquals(3, workloadService.attempts(1501L), "two failed deliveries, processed on the third");
        assertEquals(50, monthTotal("flaky.trainer", 2024, 3));
        assertEquals(redeliveredBefore + 1, meterRegistry.counter("workload.messages.redelivered").count(), 0.0);
    }

    @Test
    void persistentFailure_shouldGoToTheDlqOnTheLastAllowedDelivery() throws JMSException {
        workloadService.failTimes(1601L, Integer.MAX_VALUE);
        String body = json(1601, "broken.trainer", "2024-03-04", 20, "ADD");

        send(body);

        TextMessage dead = assertInstanceOf(TextMessage.class, jmsTemplate.receive(DLQ));
        assertEquals(body, dead.getText());
        assertEquals("RETRIES_EXHAUSTED", dead.getStringProperty(DeadLetterPublisher.DLQ_REASON));
        assertTrue(dead.getStringProperty(DeadLetterPublisher.DLQ_ERROR)
                .startsWith("CannotCreateTransactionException: database unavailable"));
        int maxAttempts = properties.maxDeliveryAttempts();
        // proves that ActiveMQ's JMSXDeliveryCount reaches the listener's headers
        assertEquals(maxAttempts, dead.getIntProperty(DeadLetterPublisher.DLQ_DELIVERY_COUNT));
        assertEquals(maxAttempts, workloadService.attempts(1601L));
        assertFalse(recordedAnywhere(1601L));
    }

    // ------------------------------------------------------------- horizontal scaling: competing consumers

    @Test
    void manyMessages_shouldBeSharedByConcurrentConsumers_andEachTrainingCountedOnce() {
        String trainer = "scale.trainer";
        // a little work per message, so that a single consumer can't drain the queue alone
        workloadService.slowDown(trainer, 5);

        // 100 trainings, every ADD delivered twice (as after a producer retry)
        for (int round = 0; round < 2; round++) {
            for (long id = 2000; id < 2100; id++) {
                send(json(id, trainer, "2024-09-15", 10, "ADD"));
            }
        }

        await().atMost(Duration.ofSeconds(30)).until(() -> monthTotal(trainer, 2024, 9) == 1000
                && repository.findByTrainerUsername(trainer).orElseThrow().getTrainings().size() == 100);
        Set<String> consumerThreads = workloadService.threadsFor(trainer);
        assertTrue(consumerThreads.size() > 1, "messages were processed by several consumers: " + consumerThreads);
    }

    // ------------------------------------------------------------- logging: transaction + operation level

    @Test
    void logs_shouldFrameEachMessageAsATransaction_withTheMainAppsTransactionId(CapturedOutput output) {
        jmsTemplate.convertAndSend(QUEUE, json(1701, "logged.trainer", "2024-04-04", 25, "ADD"), m -> {
            m.setStringProperty("_type", "trainerWorkload");
            m.setStringProperty("transactionId", "tx-from-main-app-1701");
            return m;
        });

        awaitRecorded("logged.trainer", 1701L);
        await().atMost(WAIT).until(() -> output.getOut().contains("[TRANSACTION END]")
                && output.getOut().contains("outcome=PROCESSED duration="));
        List<String> lines = output.getOut().lines().filter(l -> l.contains("tx-from-main-app-1701")).toList();
        assertTrue(lines.stream().anyMatch(l -> l.contains("[TRANSACTION START]")), lines::toString);
        assertTrue(lines.stream().anyMatch(l -> l.contains("[OPERATION] process ADD trainer=logged.trainer")),
                lines::toString);
        assertTrue(lines.stream().anyMatch(l -> l.contains("[OPERATION] created trainer document")), lines::toString);
        assertTrue(lines.stream().anyMatch(l -> l.contains("[TRANSACTION END]") && l.contains("outcome=PROCESSED")),
                lines::toString);
        assertFalse(output.getOut().contains("\"trainerFirstName\""), "message bodies are never logged");
    }

    @Test
    void messageWithoutTransactionId_shouldGetANewOne(CapturedOutput output) {
        send(json(1702, "anonymous.trainer", "2024-04-05", 15, "ADD"));

        awaitRecorded("anonymous.trainer", 1702L);
        await().atMost(WAIT).until(() -> output.getOut().contains("has no usable transactionId property"));
        assertTrue(output.getOut().lines().anyMatch(l -> l.contains("[TRANSACTION START]")
                && l.matches(".*transactionId=[0-9a-f-]{36}.*")));
    }

    // ------------------------------------------------------------- helpers

    private void send(String json) {
        jmsTemplate.convertAndSend(QUEUE, json, m -> {
            m.setStringProperty("_type", "trainerWorkload");
            return m;
        });
    }

    private static String json(long trainingId, String trainer, String date, int duration, String action) {
        return """
                {"trainingId":%d,"trainerUsername":"%s","trainerFirstName":"First","trainerLastName":"Last",\
                "isActive":true,"trainingDate":"%s","trainingDuration":%d,"actionType":"%s"}"""
                .formatted(trainingId, trainer, date, duration, action);
    }

    private void awaitRecorded(String trainer, Long... trainingIds) {
        await().atMost(WAIT).until(() -> List.of(trainingIds).stream()
                .allMatch(id -> action(trainer, id).isPresent()));
    }

    private Optional<TrainingAction> action(String trainer, long trainingId) {
        return repository.findByTrainerUsername(trainer).flatMap(document -> document.trainingAction(trainingId));
    }

    private boolean recordedAnywhere(long trainingId) {
        return repository.findAll().stream().anyMatch(document -> document.trainingAction(trainingId).isPresent());
    }

    private int monthTotal(String trainer, int year, int month) {
        TrainerMonthlySummaryResponseDto summary = workloadService.getTrainerMonthlySummaryForYear(trainer, year);
        return summary.yearlySummaries().get(0).monthlySummaries().stream()
                .filter(m -> m.month() == month)
                .mapToInt(m -> m.trainingSummaryDuration())
                .sum();
    }

    private double deadLettered(String reason) {
        var counter = meterRegistry.find("workload.messages.dead_lettered").tag("reason", reason).counter();
        return counter == null ? 0 : counter.count();
    }

    // ------------------------------------------------------------- fault injection

    @TestConfiguration
    static class FaultInjectionConfig {
        @Bean
        @Primary
        FaultInjectingWorkloadService faultInjectingWorkloadService(TrainerWorkloadServiceImpl real) {
            return new FaultInjectingWorkloadService(real);
        }
    }

    /**
     * The real service behind a thread-safe switchboard: per training ID it counts deliveries and can fail a
     * number of times (as a database outage would); per trainer it can add latency and records the consumer
     * threads. (Mockito stubbing is not safe while listener threads call the mock.)
     */
    static class FaultInjectingWorkloadService implements TrainerWorkloadService {
        private final TrainerWorkloadService delegate;
        private final Map<Long, AtomicInteger> attempts = new ConcurrentHashMap<>();
        private final Map<Long, AtomicInteger> failuresLeft = new ConcurrentHashMap<>();
        private final Map<String, Integer> delayMillis = new ConcurrentHashMap<>();
        private final Map<String, Set<String>> threads = new ConcurrentHashMap<>();

        FaultInjectingWorkloadService(TrainerWorkloadService delegate) {
            this.delegate = delegate;
        }

        void failTimes(long trainingId, int failures) {
            failuresLeft.put(trainingId, new AtomicInteger(failures));
        }

        void slowDown(String trainer, int millis) {
            delayMillis.put(trainer, millis);
        }

        int attempts(long trainingId) {
            AtomicInteger count = attempts.get(trainingId);
            return count == null ? 0 : count.get();
        }

        Set<String> threadsFor(String trainer) {
            return threads.getOrDefault(trainer, Set.of());
        }

        @Override
        public void processWorkload(TrainerWorkloadRequestDto request) {
            if (request.trainingId() != null) {
                attempts.computeIfAbsent(request.trainingId(), id -> new AtomicInteger()).incrementAndGet();
                AtomicInteger left = failuresLeft.get(request.trainingId());
                if (left != null && left.getAndDecrement() > 0) {
                    throw new CannotCreateTransactionException("database unavailable");
                }
            }
            threads.computeIfAbsent(request.trainerUsername(), t -> ConcurrentHashMap.newKeySet())
                    .add(Thread.currentThread().getName());
            Integer delay = delayMillis.get(request.trainerUsername());
            if (delay != null) {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            delegate.processWorkload(request);
        }

        @Override
        public TrainerMonthlySummaryResponseDto getTrainerMonthlySummary(String username) {
            return delegate.getTrainerMonthlySummary(username);
        }

        @Override
        public TrainerMonthlySummaryResponseDto getTrainerMonthlySummaryForYear(String username, Integer year) {
            return delegate.getTrainerMonthlySummaryForYear(username, year);
        }

        @Override
        public TrainerMonthlySummaryResponseDto getTrainerYearlySummary(String username) {
            return delegate.getTrainerYearlySummary(username);
        }

        @Override
        public List<TrainerMonthlySummaryResponseDto> findTrainersByName(String firstName, String lastName) {
            return delegate.findTrainersByName(firstName, lastName);
        }
    }
}

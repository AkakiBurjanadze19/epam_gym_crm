package com.epam_final_project.scheduler;

import com.epam_final_project.client.WorkloadServiceClient;
import com.epam_final_project.domain.WorkloadOutboxEvent;
import com.epam_final_project.exception.WorkloadServiceException;
import com.epam_final_project.outbox.WorkloadOutbox;
import com.epam_final_project.repository.WorkloadOutboxRepository;
import com.epam_final_project.metrics.BusinessMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Re-delivers workload notifications that the immediate after-commit delivery could not send.
 * <p>
 * Each PENDING event gets up to {@code app.outbox.processor.max-retries} attempts. After a failed
 * attempt the next one is delayed exponentially: base interval, then x2 each time, capped at
 * {@code app.outbox.processor.max-backoff}. With the defaults (30 s base, 30 min cap, 10 attempts)
 * an event survives a workload-service outage of about 2 hours before it is marked FAILED.
 * A permanent rejection (400, 404, 409, 422) marks the event FAILED at once.
 * <p>
 * Deliberately not {@code @Transactional}: no DB connection is held during the HTTP calls, and every
 * status update commits on its own, so a failure later in the batch can't undo earlier ones.
 */
@Component
public class WorkloadOutboxProcessor {

    private static final Logger log = LoggerFactory.getLogger(WorkloadOutboxProcessor.class);

    private final WorkloadOutboxRepository outboxRepository;
    private final WorkloadServiceClient workloadServiceClient;
    private final BusinessMetrics businessMetrics;
    private final int maxRetries;
    private final int batchSize;
    private final Duration baseBackoff;
    private final Duration maxBackoff;

    public WorkloadOutboxProcessor(
            WorkloadOutboxRepository outboxRepository,
            WorkloadServiceClient workloadServiceClient,
            BusinessMetrics businessMetrics,
            @Value("${app.outbox.processor.max-retries:10}") int maxRetries,
            @Value("${app.outbox.processor.batch-size:50}") int batchSize,
            @Value("${app.outbox.processor.interval:30000}") long baseBackoffMs,
            @Value("${app.outbox.processor.max-backoff:1800000}") long maxBackoffMs) {
        this.outboxRepository = outboxRepository;
        this.workloadServiceClient = workloadServiceClient;
        this.businessMetrics = businessMetrics;
        this.maxRetries = maxRetries;
        this.batchSize = batchSize;
        this.baseBackoff = Duration.ofMillis(baseBackoffMs);
        this.maxBackoff = Duration.ofMillis(maxBackoffMs);
    }

    @Scheduled(fixedDelayString = "${app.outbox.processor.interval:30000}")
    public void processPendingEvents() {
        LocalDateTime now = LocalDateTime.now();
        List<WorkloadOutboxEvent> dueEvents = outboxRepository.findDue(
                WorkloadOutboxEvent.OutboxStatus.PENDING, now, PageRequest.of(0, batchSize));

        if (!dueEvents.isEmpty()) {
            log.info("Processing {} due workload outbox events", dueEvents.size());
        }

        for (WorkloadOutboxEvent event : dueEvents) {
            try {
                processEvent(event, now);
            } catch (Exception e) {
                // A status update failed (DB problem): the event keeps its last committed state and
                // is retried later; the rest of the batch goes on.
                log.error("Could not update outbox event {}: {}", event.getId(), e.getMessage(), e);
            }
        }

        // Every PENDING event, including those still waiting for their backoff to elapse
        businessMetrics.updateOutboxPendingCount((int) outboxRepository.countByStatus(WorkloadOutboxEvent.OutboxStatus.PENDING));
    }

    private void processEvent(WorkloadOutboxEvent event, LocalDateTime now) {
        try {
            // The raw call, not sendWorkloadData(): the processor does its own backoff, and while the
            // circuit is open it must still probe the service at the scheduled attempts.
            workloadServiceClient.deliver(WorkloadOutbox.toRequest(event));
        } catch (Exception e) {
            recordFailure(event, e, now);
            return;
        }
        outboxRepository.markAsSent(event.getId(), WorkloadOutboxEvent.OutboxStatus.SENT, LocalDateTime.now());
        businessMetrics.incrementWorkloadOutboxSent();
        log.debug("Successfully sent outbox event {} for trainer {}", event.getId(), event.getTrainerUsername());
    }

    private void recordFailure(WorkloadOutboxEvent event, Exception e, LocalDateTime now) {
        int attempts = event.getRetryCount() + 1;
        LocalDateTime nextAttemptAt = now.plus(backoffAfter(attempts));
        outboxRepository.incrementRetryCount(event.getId(), e.getMessage(), nextAttemptAt);

        if (e instanceof WorkloadServiceException wse && wse.isPermanent()) {
            outboxRepository.markAsFailed(event.getId(), WorkloadOutboxEvent.OutboxStatus.FAILED,
                    "Rejected by workload service: " + e.getMessage());
            businessMetrics.incrementWorkloadOutboxFailed();
            log.error("Outbox event {} rejected by the workload service, marked FAILED: {}", event.getId(), e.getMessage());
        } else if (attempts >= maxRetries) {
            outboxRepository.markAsFailed(event.getId(), WorkloadOutboxEvent.OutboxStatus.FAILED,
                    "Max retries exceeded: " + e.getMessage());
            businessMetrics.incrementWorkloadOutboxFailed();
            log.warn("Outbox event {} marked as FAILED after {} attempts: {}", event.getId(), attempts, e.getMessage());
        } else {
            log.warn("Outbox event {} failed (attempt {}/{}), next attempt at {}: {}",
                    event.getId(), attempts, maxRetries, nextAttemptAt, e.getMessage());
        }
    }

    /** Delay after the given number of failed attempts: base * 2^(attempts-1), capped at maxBackoff. */
    Duration backoffAfter(int attempts) {
        int doublings = Math.min(Math.max(attempts - 1, 0), 20);
        Duration delay = baseBackoff.multipliedBy(1L << doublings);
        return delay.compareTo(maxBackoff) > 0 ? maxBackoff : delay;
    }
}

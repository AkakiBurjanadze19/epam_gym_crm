package com.epam_final_project.outbox;

import com.epam_final_project.client.WorkloadServiceClient;
import com.epam_final_project.domain.WorkloadOutboxEvent;
import com.epam_final_project.exception.WorkloadServiceException;
import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.repository.WorkloadOutboxRepository;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;

/**
 * Immediate delivery of new outbox rows, once the transaction that wrote them has committed.
 * Runs synchronously in the request thread (so the summary is up to date when the request returns),
 * but outside any transaction: no DB connection or lock is held during the HTTP call, and each
 * status update commits on its own. Never throws: the business change is already committed.
 * <ul>
 *   <li>delivered: the row is marked SENT;</li>
 *   <li>circuit open: nothing is sent, the row stays PENDING for the processor;</li>
 *   <li>transient failure (5xx, 401/403, no response): the error is recorded, the row stays PENDING
 *       for the processor (this attempt does not count towards {@code max-retries});</li>
 *   <li>permanent rejection (400, 404, 409, 422): the row is marked FAILED right away.</li>
 * </ul>
 * Rows that were not delivered are counted in {@code gym.workload.outbox.fallback}.
 */
@Component
public class WorkloadOutboxDispatcher {

    private static final Logger log = LoggerFactory.getLogger(WorkloadOutboxDispatcher.class);

    private final WorkloadOutboxRepository outboxRepository;
    private final WorkloadServiceClient workloadServiceClient;
    private final BusinessMetrics businessMetrics;

    public WorkloadOutboxDispatcher(
            WorkloadOutboxRepository outboxRepository,
            WorkloadServiceClient workloadServiceClient,
            BusinessMetrics businessMetrics) {
        this.outboxRepository = outboxRepository;
        this.workloadServiceClient = workloadServiceClient;
        this.businessMetrics = businessMetrics;
    }

    // NOT_SUPPORTED suspends the just-committed transaction: without it, the repository calls below
    // would join that finished transaction and their updates would never be committed.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void deliverAfterCommit(WorkloadOutboxEventCreated created) {
        try {
            outboxRepository.findById(created.outboxEventId())
                    .filter(event -> event.getStatus() == WorkloadOutboxEvent.OutboxStatus.PENDING)
                    .ifPresent(this::deliver);
        } catch (Exception e) {
            log.error("Immediate delivery of outbox event {} failed unexpectedly; the processor will retry it",
                    created.outboxEventId(), e);
        }
    }

    private void deliver(WorkloadOutboxEvent event) {
        try {
            workloadServiceClient.sendWorkloadData(WorkloadOutbox.toRequest(event));
        } catch (CallNotPermittedException e) {
            businessMetrics.incrementWorkloadOutboxFallback();
            log.warn("Circuit breaker open: outbox event {} (training {}) left for the processor",
                    event.getId(), event.getTrainingId());
            return;
        } catch (WorkloadServiceException e) {
            businessMetrics.incrementWorkloadOutboxFallback();
            if (e.isPermanent()) {
                outboxRepository.markAsFailed(event.getId(), WorkloadOutboxEvent.OutboxStatus.FAILED,
                        "Rejected by workload service: " + e.getMessage());
                businessMetrics.incrementWorkloadOutboxFailed();
                log.error("Outbox event {} (training {}) rejected by the workload service, marked FAILED: {}",
                        event.getId(), event.getTrainingId(), e.getMessage());
            } else {
                outboxRepository.recordError(event.getId(), e.getMessage());
                log.warn("Immediate delivery of outbox event {} (training {}) failed, left for the processor: {}",
                        event.getId(), event.getTrainingId(), e.getMessage());
            }
            return;
        }
        outboxRepository.markAsSent(event.getId(), WorkloadOutboxEvent.OutboxStatus.SENT, LocalDateTime.now());
        businessMetrics.incrementWorkloadOutboxSent();
    }
}

package com.epam_final_project.outbox;

import com.epam_final_project.domain.WorkloadOutboxEvent;
import com.epam_final_project.messaging.WorkloadMessagePublisher;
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
 * Immediate publish of new outbox rows to ActiveMQ, once the transaction that wrote them has committed.
 * Runs in the request thread but outside any transaction: no DB connection or lock is held while talking to
 * the broker, and each status update commits on its own. Never throws: the business change is already
 * committed.
 * <ul>
 *   <li>published (the broker stored the message): the row is marked SENT;</li>
 *   <li>circuit open: nothing is sent, the row stays PENDING for the processor;</li>
 *   <li>broker unreachable or refusing the message: the error is recorded and the row stays PENDING for the
 *       processor (this attempt does not count towards {@code max-retries}).</li>
 * </ul>
 * Whether the message is valid is decided by the consumer, which sends invalid ones to its dead letter queue.
 * Rows that were not published are counted in {@code gym.workload.outbox.fallback}.
 */
@Component
public class WorkloadOutboxDispatcher {

    private static final Logger log = LoggerFactory.getLogger(WorkloadOutboxDispatcher.class);

    private final WorkloadOutboxRepository outboxRepository;
    private final WorkloadMessagePublisher messagePublisher;
    private final BusinessMetrics businessMetrics;

    public WorkloadOutboxDispatcher(
            WorkloadOutboxRepository outboxRepository,
            WorkloadMessagePublisher messagePublisher,
            BusinessMetrics businessMetrics) {
        this.outboxRepository = outboxRepository;
        this.messagePublisher = messagePublisher;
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
                    .ifPresent(this::publish);
        } catch (Exception e) {
            log.error("Immediate publish of outbox event {} failed unexpectedly; the processor will retry it",
                    created.outboxEventId(), e);
        }
    }

    private void publish(WorkloadOutboxEvent event) {
        try {
            messagePublisher.publishWithCircuitBreaker(event);
        } catch (CallNotPermittedException e) {
            businessMetrics.incrementWorkloadOutboxFallback();
            log.warn("Circuit breaker open: outbox event {} (training {}) left for the processor",
                    event.getId(), event.getTrainingId());
            return;
        } catch (Exception e) {
            businessMetrics.incrementWorkloadOutboxFallback();
            outboxRepository.recordError(event.getId(), e.getMessage());
            log.warn("Immediate publish of outbox event {} (training {}) failed, left for the processor: {}",
                    event.getId(), event.getTrainingId(), e.getMessage());
            return;
        }
        outboxRepository.markAsSent(event.getId(), WorkloadOutboxEvent.OutboxStatus.SENT, LocalDateTime.now());
        businessMetrics.incrementWorkloadOutboxSent();
    }
}

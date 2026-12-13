package com.epam_final_project.outbox;

/**
 * Published inside the business transaction for every outbox row written there.
 * {@link WorkloadOutboxDispatcher} delivers the row once that transaction has committed.
 */
public record WorkloadOutboxEventCreated(Long outboxEventId) {
}

package com.epam_final_project.repository;

import com.epam_final_project.domain.WorkloadOutboxEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The status updates are {@code @Transactional} on their own. Call them outside any transaction
 * (outbox processor, after-commit delivery) so that each one commits immediately and a later
 * failure can't roll it back.
 */
public interface WorkloadOutboxRepository extends JpaRepository<WorkloadOutboxEvent, Long> {

    List<WorkloadOutboxEvent> findByStatusOrderByCreatedAtAsc(WorkloadOutboxEvent.OutboxStatus status);

    /** PENDING events whose backoff has elapsed, oldest first (so ADD is retried before its DELETE). */
    @Query("""
            SELECT e FROM WorkloadOutboxEvent e
            WHERE e.status = :status AND (e.nextAttemptAt IS NULL OR e.nextAttemptAt <= :now)
            ORDER BY e.createdAt ASC, e.id ASC
            """)
    List<WorkloadOutboxEvent> findDue(@Param("status") WorkloadOutboxEvent.OutboxStatus status,
                                      @Param("now") LocalDateTime now,
                                      Pageable page);

    @Modifying
    @Transactional
    @Query("UPDATE WorkloadOutboxEvent e SET e.status = :status, e.sentAt = :sentAt WHERE e.id = :id")
    int markAsSent(@Param("id") Long id, @Param("status") WorkloadOutboxEvent.OutboxStatus status, @Param("sentAt") LocalDateTime sentAt);

    @Modifying
    @Transactional
    @Query("""
            UPDATE WorkloadOutboxEvent e
            SET e.retryCount = e.retryCount + 1, e.errorMessage = :errorMessage, e.nextAttemptAt = :nextAttemptAt
            WHERE e.id = :id
            """)
    int incrementRetryCount(@Param("id") Long id, @Param("errorMessage") String errorMessage,
                            @Param("nextAttemptAt") LocalDateTime nextAttemptAt);

    /** Records why the immediate delivery failed, without counting it as a processor attempt. */
    @Modifying
    @Transactional
    @Query("UPDATE WorkloadOutboxEvent e SET e.errorMessage = :errorMessage WHERE e.id = :id")
    int recordError(@Param("id") Long id, @Param("errorMessage") String errorMessage);

    @Modifying
    @Transactional
    @Query("UPDATE WorkloadOutboxEvent e SET e.status = :status, e.errorMessage = :errorMessage WHERE e.id = :id")
    int markAsFailed(@Param("id") Long id, @Param("status") WorkloadOutboxEvent.OutboxStatus status, @Param("errorMessage") String errorMessage);

    long countByStatus(WorkloadOutboxEvent.OutboxStatus status);
}
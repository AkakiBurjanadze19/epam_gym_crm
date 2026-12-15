package com.epam_final_project.scheduler;

import com.epam_final_project.domain.WorkloadOutboxEvent;
import com.epam_final_project.messaging.WorkloadMessagePublisher;
import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.repository.WorkloadOutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.jms.UncategorizedJmsException;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WorkloadOutboxProcessorTest {

    private static final int MAX_RETRIES = 10;
    private static final int BATCH_SIZE = 50;
    private static final long BASE_MS = 30_000;
    private static final long MAX_BACKOFF_MS = 1_800_000;

    @Mock
    private WorkloadOutboxRepository outboxRepository;

    @Mock
    private WorkloadMessagePublisher messagePublisher;

    @Mock
    private BusinessMetrics businessMetrics;

    private WorkloadOutboxProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new WorkloadOutboxProcessor(outboxRepository, messagePublisher, businessMetrics,
                MAX_RETRIES, BATCH_SIZE, BASE_MS, MAX_BACKOFF_MS);
    }

    private static WorkloadOutboxEvent event(long id, int retryCount) {
        return WorkloadOutboxEvent.builder()
                .id(id)
                .trainingId(42L)
                .trainerUsername("trainer.jane")
                .trainerFirstName("Jane")
                .trainerLastName("Doe")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 15).atStartOfDay())
                .trainingDuration(60)
                .actionType(WorkloadOutboxEvent.ActionType.ADD)
                .status(WorkloadOutboxEvent.OutboxStatus.PENDING)
                .retryCount(retryCount)
                .createdAt(LocalDateTime.now())
                .build();
    }

    private void givenDue(WorkloadOutboxEvent... events) {
        when(outboxRepository.findDue(eq(WorkloadOutboxEvent.OutboxStatus.PENDING), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(events));
    }

    @Test
    void processPendingEvents_shouldDoNothingWhenNoEventsAreDue() {
        when(outboxRepository.findDue(any(), any(), any())).thenReturn(Collections.emptyList());
        when(outboxRepository.countByStatus(WorkloadOutboxEvent.OutboxStatus.PENDING)).thenReturn(0L);

        processor.processPendingEvents();

        verify(businessMetrics).updateOutboxPendingCount(0);
        verifyNoInteractions(messagePublisher);
        verify(outboxRepository, never()).markAsSent(anyLong(), any(), any());
    }

    @Test
    void processPendingEvents_shouldRequestOneBatchOfDueEvents() {
        when(outboxRepository.findDue(any(), any(), any())).thenReturn(Collections.emptyList());

        processor.processPendingEvents();

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(outboxRepository).findDue(eq(WorkloadOutboxEvent.OutboxStatus.PENDING), any(), page.capture());
        assertEquals(BATCH_SIZE, page.getValue().getPageSize());
    }

    @Test
    void processPendingEvents_shouldPublishAndMarkAsSent() {
        WorkloadOutboxEvent event = event(1L, 0);
        givenDue(event);

        processor.processPendingEvents();

        // Without the circuit breaker: the processor keeps probing the broker at its own backoff
        verify(messagePublisher).publish(event);
        verify(messagePublisher, never()).publishWithCircuitBreaker(any());
        verify(outboxRepository).markAsSent(eq(1L), eq(WorkloadOutboxEvent.OutboxStatus.SENT), any());
        verify(businessMetrics).incrementWorkloadOutboxSent();
    }

    @Test
    void processPendingEvents_shouldScheduleRetryWithBackoffOnFailure() {
        givenDue(event(1L, 2));
        doThrow(new RuntimeException("Server error")).when(messagePublisher).publish(any());
        LocalDateTime before = LocalDateTime.now();

        processor.processPendingEvents();

        // Third failed attempt -> next attempt after 30 s * 2^2 = 2 min
        ArgumentCaptor<LocalDateTime> next = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(outboxRepository).incrementRetryCount(eq(1L), contains("Server error"), next.capture());
        Duration delay = Duration.between(before, next.getValue());
        assertTrue(delay.compareTo(Duration.ofSeconds(119)) >= 0 && delay.compareTo(Duration.ofSeconds(121)) <= 0,
                "unexpected delay " + delay);
        verify(outboxRepository, never()).markAsSent(anyLong(), any(), any());
        verify(outboxRepository, never()).markAsFailed(anyLong(), any(), any());
        verify(businessMetrics, never()).incrementWorkloadOutboxFailed();
    }

    @Test
    void processPendingEvents_shouldMarkAsFailedAfterMaxRetries() {
        givenDue(event(2L, MAX_RETRIES - 1));
        doThrow(new RuntimeException("Server error")).when(messagePublisher).publish(any());

        processor.processPendingEvents();

        verify(outboxRepository).incrementRetryCount(eq(2L), contains("Server error"), any());
        verify(outboxRepository).markAsFailed(eq(2L), eq(WorkloadOutboxEvent.OutboxStatus.FAILED), contains("Max retries exceeded"));
        verify(businessMetrics).incrementWorkloadOutboxFailed();
    }

    @Test
    void processPendingEvents_shouldContinueWithNextEventAfterAFailure() {
        givenDue(event(1L, 0), event(2L, 0));
        doThrow(new RuntimeException("boom")).doNothing().when(messagePublisher).publish(any());

        processor.processPendingEvents();

        verify(outboxRepository).incrementRetryCount(eq(1L), any(), any());
        verify(outboxRepository).markAsSent(eq(2L), any(), any());
    }

    @Test
    void processPendingEvents_shouldKeepRetrying_whenBrokerIsUnreachable() {
        givenDue(event(4L, 0));
        doThrow(new UncategorizedJmsException("Could not connect to broker URL: tcp://activemq:61616"))
                .when(messagePublisher).publish(any());

        processor.processPendingEvents();

        verify(outboxRepository).incrementRetryCount(eq(4L), contains("Could not connect"), any());
        verify(outboxRepository, never()).markAsFailed(anyLong(), any(), any());
        verify(outboxRepository, never()).markAsSent(anyLong(), any(), any());
    }

    @Test
    void processPendingEvents_shouldNotCountDeliveredEventAsFailed_whenStatusUpdateFails() {
        givenDue(event(1L, 0), event(2L, 0));
        when(outboxRepository.markAsSent(eq(1L), any(), any())).thenThrow(new IllegalStateException("db down"));

        processor.processPendingEvents();

        // Event 1 was delivered: no retry is recorded for it, and the batch goes on with event 2
        verify(outboxRepository, never()).incrementRetryCount(anyLong(), any(), any());
        verify(outboxRepository).markAsSent(eq(2L), eq(WorkloadOutboxEvent.OutboxStatus.SENT), any());
        verify(messagePublisher, times(2)).publish(any());
    }

    @Test
    void processPendingEvents_shouldReportAllPendingEventsInGauge() {
        givenDue(event(1L, 0));
        when(outboxRepository.countByStatus(WorkloadOutboxEvent.OutboxStatus.PENDING)).thenReturn(7L);

        processor.processPendingEvents();

        verify(businessMetrics).updateOutboxPendingCount(7);
    }

    @Test
    void backoffAfter_shouldDoubleUpToTheCap() {
        assertEquals(Duration.ofSeconds(30), processor.backoffAfter(1));
        assertEquals(Duration.ofSeconds(60), processor.backoffAfter(2));
        assertEquals(Duration.ofMinutes(16), processor.backoffAfter(6));
        assertEquals(Duration.ofMinutes(30), processor.backoffAfter(7));
        assertEquals(Duration.ofMinutes(30), processor.backoffAfter(500));
    }
}

package com.epam_final_project.trainerworkload.service;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.dto.response.MonthlySummaryDto;
import com.epam_final_project.trainerworkload.dto.response.TrainerMonthlySummaryResponseDto;
import com.epam_final_project.trainerworkload.dto.response.YearlySummaryDto;
import com.epam_final_project.trainerworkload.model.TrainerWorkload;
import com.epam_final_project.trainerworkload.repository.MonthlySummaryProjection;
import com.epam_final_project.trainerworkload.repository.TrainerWorkloadRepository;
import com.epam_final_project.trainerworkload.repository.YearMonthSummaryProjection;
import com.epam_final_project.trainerworkload.service.impl.TrainerWorkloadServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class TrainerWorkloadServiceImplTest {

    @Mock
    private TrainerWorkloadRepository trainerWorkloadRepository;

    // TransactionTemplate runs the callback between getTransaction and commit/rollback, which do nothing here
    @Mock
    private PlatformTransactionManager transactionManager;

    private TrainerWorkloadServiceImpl trainerWorkloadService;

    private TrainerWorkloadRequestDto addRequest;
    private TrainerWorkloadRequestDto deleteRequest;

    @BeforeEach
    void setUp() {
        trainerWorkloadService = new TrainerWorkloadServiceImpl(trainerWorkloadRepository, transactionManager);
        addRequest = request(101L, TrainerWorkloadRequestDto.ActionType.ADD);
        deleteRequest = request(101L, TrainerWorkloadRequestDto.ActionType.DELETE);
    }

    private static TrainerWorkloadRequestDto request(Long trainingId, TrainerWorkloadRequestDto.ActionType action) {
        return new TrainerWorkloadRequestDto(trainingId, "jane.trainer", "Jane", "Trainer", true,
                LocalDate.of(2024, 1, 15), 60, action);
    }

    private static TrainerWorkload row(Long trainingId, boolean deleted) {
        return TrainerWorkload.builder().id(7L).trainingId(trainingId).trainerUsername("jane.trainer")
                .trainerFirstName("Old").trainerLastName("Name").isActive(false)
                .trainingDate(LocalDate.of(2024, 1, 15)).trainingDuration(60).deleted(deleted).build();
    }

    @Test
    void processWorkload_shouldInsertCountedRow_whenAddIsNew() {
        when(trainerWorkloadRepository.findByTrainingId(101L)).thenReturn(Optional.empty());

        trainerWorkloadService.processWorkload(addRequest);

        ArgumentCaptor<TrainerWorkload> saved = ArgumentCaptor.forClass(TrainerWorkload.class);
        verify(trainerWorkloadRepository).saveAndFlush(saved.capture());
        assertEquals(101L, saved.getValue().getTrainingId());
        assertFalse(saved.getValue().isDeleted());
        verify(transactionManager).commit(any());
    }

    @Test
    void processWorkload_shouldAddSecondTrainingOnSameDay_whenTrainingIdDiffers() {
        when(trainerWorkloadRepository.findByTrainingId(any())).thenReturn(Optional.empty());

        trainerWorkloadService.processWorkload(addRequest);
        trainerWorkloadService.processWorkload(request(102L, TrainerWorkloadRequestDto.ActionType.ADD));

        verify(trainerWorkloadRepository, times(2)).saveAndFlush(any(TrainerWorkload.class));
    }

    @Test
    void processWorkload_shouldNotAddDuplicate_whenTrainingAlreadyRecorded() {
        when(trainerWorkloadRepository.findByTrainingId(101L)).thenReturn(Optional.of(row(101L, false)));

        trainerWorkloadService.processWorkload(addRequest);

        verify(trainerWorkloadRepository, never()).saveAndFlush(any(TrainerWorkload.class));
    }

    @Test
    void processWorkload_shouldIgnoreLateAdd_whenTrainingAlreadyDeleted() {
        when(trainerWorkloadRepository.findByTrainingId(101L)).thenReturn(Optional.of(row(101L, true)));

        trainerWorkloadService.processWorkload(addRequest);

        verify(trainerWorkloadRepository, never()).saveAndFlush(any(TrainerWorkload.class));
    }

    @Test
    void processWorkload_shouldAddTraining_whenNoTrainingIdGiven() {
        trainerWorkloadService.processWorkload(request(null, TrainerWorkloadRequestDto.ActionType.ADD));

        verify(trainerWorkloadRepository, never()).findByTrainingId(any());
        ArgumentCaptor<TrainerWorkload> saved = ArgumentCaptor.forClass(TrainerWorkload.class);
        verify(trainerWorkloadRepository).save(saved.capture());
        assertNull(saved.getValue().getTrainingId());
        assertFalse(saved.getValue().isDeleted());
    }

    @Test
    void processWorkload_shouldMarkRowDeleted_andTakeTrainerInfoFromTheDelete() {
        TrainerWorkload existing = row(101L, false);
        when(trainerWorkloadRepository.findByTrainingId(101L)).thenReturn(Optional.of(existing));

        trainerWorkloadService.processWorkload(deleteRequest);

        verify(trainerWorkloadRepository).saveAndFlush(existing);
        assertTrue(existing.isDeleted());
        assertEquals("Jane", existing.getTrainerFirstName());
        assertEquals("Trainer", existing.getTrainerLastName());
        assertTrue(existing.getIsActive());
        verify(trainerWorkloadRepository, never()).delete(any(TrainerWorkload.class));
    }

    @Test
    void processWorkload_shouldStoreDeletedRow_whenDeleteArrivesBeforeAdd() {
        when(trainerWorkloadRepository.findByTrainingId(101L)).thenReturn(Optional.empty());

        trainerWorkloadService.processWorkload(deleteRequest);

        // The deleted row makes a late ADD for this training a no-op
        ArgumentCaptor<TrainerWorkload> saved = ArgumentCaptor.forClass(TrainerWorkload.class);
        verify(trainerWorkloadRepository).saveAndFlush(saved.capture());
        assertEquals(101L, saved.getValue().getTrainingId());
        assertTrue(saved.getValue().isDeleted());
    }

    @Test
    void processWorkload_shouldIgnoreDuplicateDelete() {
        when(trainerWorkloadRepository.findByTrainingId(101L)).thenReturn(Optional.of(row(101L, true)));

        trainerWorkloadService.processWorkload(deleteRequest);

        verify(trainerWorkloadRepository, never()).saveAndFlush(any(TrainerWorkload.class));
    }

    @Test
    void processWorkload_shouldMarkOneMatchingLegacyRowDeleted_whenNoTrainingIdGiven() {
        TrainerWorkload match = row(null, false);
        when(trainerWorkloadRepository.findOldestLegacyMatch("jane.trainer", LocalDate.of(2024, 1, 15), 60))
                .thenReturn(Optional.of(match));

        trainerWorkloadService.processWorkload(request(null, TrainerWorkloadRequestDto.ActionType.DELETE));

        assertTrue(match.isDeleted());
        verify(trainerWorkloadRepository).saveAndFlush(match);
        verify(trainerWorkloadRepository, never()).findByTrainingId(any());
    }

    @Test
    void processWorkload_shouldChangeNothing_whenNoLegacyMatchAndNoTrainingIdGiven() {
        when(trainerWorkloadRepository.findOldestLegacyMatch(any(), any(), any())).thenReturn(Optional.empty());

        trainerWorkloadService.processWorkload(request(null, TrainerWorkloadRequestDto.ActionType.DELETE));

        verify(trainerWorkloadRepository, never()).save(any(TrainerWorkload.class));
        verify(trainerWorkloadRepository, never()).saveAndFlush(any(TrainerWorkload.class));
    }

    @Test
    void processWorkload_shouldRetryOnce_andSucceed_whenAConcurrentAddInsertedTheRowFirst() {
        // 1st attempt: row not there yet, insert collides with the concurrent ADD; 2nd attempt sees its row
        when(trainerWorkloadRepository.findByTrainingId(101L))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(row(101L, false)));
        when(trainerWorkloadRepository.saveAndFlush(any(TrainerWorkload.class)))
                .thenThrow(new DataIntegrityViolationException("uk_trainer_workloads_training_id"))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertDoesNotThrow(() -> trainerWorkloadService.processWorkload(deleteRequest));

        // 1st: insert as deleted (failed, rolled back); 2nd: the concurrent ADD's row is marked deleted
        ArgumentCaptor<TrainerWorkload> saved = ArgumentCaptor.forClass(TrainerWorkload.class);
        verify(trainerWorkloadRepository, times(2)).saveAndFlush(saved.capture());
        assertNull(saved.getAllValues().get(0).getId());
        assertEquals(7L, saved.getAllValues().get(1).getId());
        assertTrue(saved.getAllValues().get(1).isDeleted());
        verify(transactionManager).rollback(any());
        verify(transactionManager).commit(any());
    }

    @Test
    void processWorkload_shouldRetryOnce_onLockTimeout() {
        when(trainerWorkloadRepository.findByTrainingId(101L))
                .thenThrow(new PessimisticLockingFailureException("lock timeout"))
                .thenReturn(Optional.of(row(101L, false)));

        assertDoesNotThrow(() -> trainerWorkloadService.processWorkload(addRequest));

        verify(trainerWorkloadRepository, times(2)).findByTrainingId(101L);
        verify(trainerWorkloadRepository, never()).saveAndFlush(any(TrainerWorkload.class));
    }

    @Test
    void processWorkload_shouldPropagate_whenTheRetryFailsToo() {
        when(trainerWorkloadRepository.findByTrainingId(101L)).thenReturn(Optional.empty());
        when(trainerWorkloadRepository.saveAndFlush(any(TrainerWorkload.class)))
                .thenThrow(new DataIntegrityViolationException("still failing"));

        assertThrows(DataIntegrityViolationException.class, () -> trainerWorkloadService.processWorkload(addRequest));

        verify(trainerWorkloadRepository, times(2)).saveAndFlush(any(TrainerWorkload.class));
    }

    @Test
    void processWorkload_shouldNotRetry_onOtherErrors() {
        when(trainerWorkloadRepository.findByTrainingId(101L)).thenThrow(new IllegalStateException("boom"));

        assertThrows(IllegalStateException.class, () -> trainerWorkloadService.processWorkload(addRequest));

        verify(trainerWorkloadRepository, times(1)).findByTrainingId(101L);
    }

    @Test
    void getTrainerMonthlySummary_shouldReturnSummary_whenDataExists() {
        // Mock the new single-query method
        var proj1 = mock(YearMonthSummaryProjection.class);
        when(proj1.getYear()).thenReturn(2024);
        when(proj1.getMonth()).thenReturn(1);
        when(proj1.getTrainingSummaryDuration()).thenReturn(120);

        var proj2 = mock(YearMonthSummaryProjection.class);
        when(proj2.getYear()).thenReturn(2024);
        when(proj2.getMonth()).thenReturn(2);
        when(proj2.getTrainingSummaryDuration()).thenReturn(90);

        when(trainerWorkloadRepository.findAllMonthlySummariesByUsername("jane.trainer"))
                .thenReturn(List.of(proj1, proj2));

        TrainerWorkload recent = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .createdAt(LocalDateTime.now())
                .build();

        when(trainerWorkloadRepository.findLatestByTrainerUsername("jane.trainer"))
                .thenReturn(Optional.of(recent));

        TrainerMonthlySummaryResponseDto result = trainerWorkloadService.getTrainerMonthlySummary("jane.trainer");

        assertNotNull(result);
        assertEquals("jane.trainer", result.trainerUsername());
        assertEquals("Jane", result.trainerFirstName());
        assertEquals("Trainer", result.trainerLastName());
        assertTrue(result.trainerStatus());
        assertEquals(1, result.yearlySummaries().size());
        assertEquals(2024, result.yearlySummaries().get(0).year());
        assertEquals(2, result.yearlySummaries().get(0).monthlySummaries().size());
    }

    @Test
    void getTrainerMonthlySummary_shouldReturnEmptySummary_whenNoData() {
        when(trainerWorkloadRepository.findAllMonthlySummariesByUsername("jane.trainer"))
                .thenReturn(List.of());

        when(trainerWorkloadRepository.findLatestByTrainerUsername("jane.trainer"))
                .thenReturn(Optional.empty());

        TrainerMonthlySummaryResponseDto result = trainerWorkloadService.getTrainerMonthlySummary("jane.trainer");

        assertNotNull(result);
        assertEquals("jane.trainer", result.trainerUsername());
        assertEquals("", result.trainerFirstName());
        assertEquals("", result.trainerLastName());
        assertFalse(result.trainerStatus());
        assertTrue(result.yearlySummaries().isEmpty());
    }

    @Test
    void getTrainerMonthlySummaryForYear_shouldReturnSummaryForSpecificYear() {
        MonthlySummaryProjection proj1 = mock(MonthlySummaryProjection.class);
        when(proj1.getMonth()).thenReturn(1);
        when(proj1.getTrainingSummaryDuration()).thenReturn(120);

        when(trainerWorkloadRepository.findMonthlySummaryByUsernameAndYear("jane.trainer", 2024))
                .thenReturn(List.of(proj1));

        TrainerWorkload recent = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .createdAt(LocalDateTime.now())
                .build();

        when(trainerWorkloadRepository.findLatestByTrainerUsername("jane.trainer"))
                .thenReturn(Optional.of(recent));

        TrainerMonthlySummaryResponseDto result = trainerWorkloadService.getTrainerMonthlySummaryForYear("jane.trainer", 2024);

        assertNotNull(result);
        assertEquals("jane.trainer", result.trainerUsername());
        assertEquals(1, result.yearlySummaries().size());
        assertEquals(2024, result.yearlySummaries().get(0).year());
        assertEquals(1, result.yearlySummaries().get(0).monthlySummaries().size());
        assertEquals(1, result.yearlySummaries().get(0).monthlySummaries().get(0).month());
        assertEquals(120, result.yearlySummaries().get(0).monthlySummaries().get(0).trainingSummaryDuration());
    }
}
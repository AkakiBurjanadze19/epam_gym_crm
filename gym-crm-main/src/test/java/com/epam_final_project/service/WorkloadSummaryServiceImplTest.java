package com.epam_final_project.service;

import com.epam_final_project.client.WorkloadServiceClient;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.dto.trainer.response.TrainerWorkloadSummaryDto;
import com.epam_final_project.service.impl.WorkloadSummaryServiceImpl;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WorkloadSummaryServiceImplTest {

    @Mock
    private TrainerDao trainerDao;

    @Mock
    private WorkloadServiceClient workloadServiceClient;

    @InjectMocks
    private WorkloadSummaryServiceImpl service;

    @Test
    void getTrainerWorkload_shouldDelegateToClient_whenTrainerExists() {
        var summary = new TrainerWorkloadSummaryDto("jane", "Jane", "T", true, List.of());
        when(trainerDao.findByUsername("jane")).thenReturn(Optional.of(new Trainer()));
        when(workloadServiceClient.getTrainerSummary("jane", 2024)).thenReturn(summary);

        assertSame(summary, service.getTrainerWorkload("jane", 2024));
    }

    @Test
    void getTrainerWorkload_shouldThrowNotFound_whenTrainerMissing() {
        when(trainerDao.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.getTrainerWorkload("ghost", null));
        verifyNoInteractions(workloadServiceClient);
    }

    @Test
    void getTrainerWorkload_shouldRejectYearsThatAreNotFourDigits() {
        assertThrows(IllegalArgumentException.class, () -> service.getTrainerWorkload("jane", 99));
        assertThrows(IllegalArgumentException.class, () -> service.getTrainerWorkload("jane", 10000));
        verifyNoInteractions(trainerDao, workloadServiceClient);
    }
}

package com.epam_final_project.trainerworkload.service;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.dto.response.TrainerMonthlySummaryResponseDto;

public interface TrainerWorkloadService {
    void processWorkload(TrainerWorkloadRequestDto request);

    TrainerMonthlySummaryResponseDto getTrainerMonthlySummary(String username);

    TrainerMonthlySummaryResponseDto getTrainerMonthlySummaryForYear(String username, Integer year);

    TrainerMonthlySummaryResponseDto getTrainerYearlySummary(String username);
}
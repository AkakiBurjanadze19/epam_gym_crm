package com.epam_final_project.trainerworkload.service;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.dto.response.TrainerMonthlySummaryResponseDto;

import java.util.List;

public interface TrainerWorkloadService {
    void processWorkload(TrainerWorkloadRequestDto request);

    TrainerMonthlySummaryResponseDto getTrainerMonthlySummary(String username);

    TrainerMonthlySummaryResponseDto getTrainerMonthlySummaryForYear(String username, Integer year);

    TrainerMonthlySummaryResponseDto getTrainerYearlySummary(String username);

    /**
     * Summaries of every trainer with exactly this first and last name (case-sensitive), ordered by username;
     * empty when there is none. Uses the compound (trainerFirstName, trainerLastName) index.
     */
    List<TrainerMonthlySummaryResponseDto> findTrainersByName(String firstName, String lastName);
}
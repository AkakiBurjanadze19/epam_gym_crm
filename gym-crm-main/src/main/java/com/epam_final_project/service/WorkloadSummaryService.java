package com.epam_final_project.service;

import com.epam_final_project.dto.trainer.response.TrainerWorkloadSummaryDto;

public interface WorkloadSummaryService {

    /**
     * Reads the trainer's workload summary from trainer-workload-service.
     *
     * @param year optional 4-digit year; {@code null} returns all years
     */
    TrainerWorkloadSummaryDto getTrainerWorkload(String trainerUsername, Integer year);
}

package com.epam_final_project.service.impl;

import com.epam_final_project.client.WorkloadServiceClient;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.dto.trainer.response.TrainerWorkloadSummaryDto;
import com.epam_final_project.service.WorkloadSummaryService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class WorkloadSummaryServiceImpl implements WorkloadSummaryService {

    private final TrainerDao trainerDao;
    private final WorkloadServiceClient workloadServiceClient;

    public WorkloadSummaryServiceImpl(TrainerDao trainerDao, WorkloadServiceClient workloadServiceClient) {
        this.trainerDao = trainerDao;
        this.workloadServiceClient = workloadServiceClient;
    }

    @Override
    public TrainerWorkloadSummaryDto getTrainerWorkload(String trainerUsername, Integer year) {
        if (year != null && (year < 1000 || year > 9999)) {
            throw new IllegalArgumentException("Year must have 4 digits");
        }
        if (trainerDao.findByUsername(trainerUsername).isEmpty()) {
            throw new EntityNotFoundException("Trainer not found: " + trainerUsername);
        }
        return workloadServiceClient.getTrainerSummary(trainerUsername, year);
    }
}

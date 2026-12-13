package com.epam_final_project.service;

import com.epam_final_project.domain.Trainee;
import com.epam_final_project.dto.training.request.CreateTrainingRequestDto;

public interface TrainingService {
    void createTraining(CreateTrainingRequestDto request, String authUsername);
    void deleteTraining(Integer trainingId, String authUsername);

    /**
     * Deletes all trainings of the trainee, queueing a workload DELETE notification for each.
     * Part of the caller's transaction (used when the trainee itself is deleted).
     */
    void deleteAllTrainingsOf(Trainee trainee);
}

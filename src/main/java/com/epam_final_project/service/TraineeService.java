package com.epam_final_project.service;

import com.epam_final_project.dto.trainee.request.CreateTraineeRequest;
import com.epam_final_project.dto.trainee.request.UpdateTraineeProfileRequestDto;
import com.epam_final_project.dto.trainee.response.TraineeProfileDto;
import com.epam_final_project.dto.trainee.response.UpdateTraineeProfileResponseDto;
import com.epam_final_project.dto.trainee.response.TraineeRegistrationResponseDto;
import com.epam_final_project.dto.trainer.response.TrainerSummaryDto;
import com.epam_final_project.dto.training.response.TraineeTrainingResponseDto;

import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TraineeService {
    TraineeRegistrationResponseDto createTrainee(CreateTraineeRequest request);

    UpdateTraineeProfileResponseDto updateTrainee(
            UpdateTraineeProfileRequestDto request,
            String username
    );

    Optional<TraineeProfileDto> selectTraineeByUsername(String username);

    void activateDeactivateTrainee(String username, boolean isActive);

    void deleteTraineeByUsername(String traineeUsername);

    List<TraineeTrainingResponseDto> getTrainingsByUsernameAndCriteria(
            String username,
            LocalDate fromDate,
            LocalDate toDate,
            String trainerName,
            String trainingTypeName
    );

    List<TrainerSummaryDto> updateTraineeTrainers(
            String traineeUsername,
            List<String> updatedTrainerUsernames
    );
}
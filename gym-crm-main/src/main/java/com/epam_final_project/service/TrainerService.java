package com.epam_final_project.service;

import com.epam_final_project.dto.trainer.request.UpdateTrainerProfileRequestDto;
import com.epam_final_project.dto.trainer.response.TrainerProfileDto;
import com.epam_final_project.dto.trainer.response.TrainerSummaryDto;
import com.epam_final_project.dto.trainer.request.CreateTrainerRequest;
import com.epam_final_project.dto.trainer.response.TrainerRegistrationResponseDto;
import com.epam_final_project.dto.trainer.response.UpdateTrainerProfileResponseDto;
import com.epam_final_project.dto.training.response.TrainerTrainingResponseDto;
import com.epam_final_project.dto.common.TraineeSummaryDto;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TrainerService {
    TrainerRegistrationResponseDto createTrainer(CreateTrainerRequest request);

    UpdateTrainerProfileResponseDto updateTrainer(
            UpdateTrainerProfileRequestDto request,
            String username
    );

    Optional<TrainerProfileDto> selectTrainerByUsername(String username);

    void activateDeactivateTrainer(String username, boolean isActive);

    List<TrainerTrainingResponseDto> getTrainingsByUsernameAndCriteria(
            String trainerUsername,
            LocalDate fromDate,
            LocalDate toDate,
            String traineeName
    );

    List<TrainerSummaryDto> getTrainersNotAssignedOnTraineeByTraineeUsername(String username);
}
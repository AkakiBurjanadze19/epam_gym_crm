package com.epam_final_project.dto.training.request;

import com.epam_final_project.validation.TrainingLimits;
import com.epam_final_project.validation.ValidTrainingDate;
import com.epam_final_project.validation.ValidTrainingDuration;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateTrainingRequestDto(
        @NotBlank(message = "Trainee username is required")
        String traineeUsername,

        @NotBlank(message = "Trainer username is required")
        String trainerUsername,

        @NotBlank(message = "Training name is required")
        @Size(max = TrainingLimits.MAX_NAME_LENGTH, message = "Training name must be at most {max} characters")
        String trainingName,

        @NotNull(message = "Training date is required")
        @ValidTrainingDate
        LocalDate trainingDate,

        @NotNull(message = "Training duration is required")
        @ValidTrainingDuration
        Integer trainingDuration
) {
}

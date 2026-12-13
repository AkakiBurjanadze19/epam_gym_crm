package com.epam_final_project.dto.trainee.request;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record UpdateTraineeTrainerListRequestDto(
        @NotEmpty
        List<String> trainerUsernames
) {
}
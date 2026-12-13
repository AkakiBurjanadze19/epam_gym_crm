package com.epam_final_project.dto.training.response;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDate;

public record TrainerTrainingResponseDto(
        String trainingName,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        LocalDate trainingDate,
        String trainingType,
        int trainingDuration,
        String traineeName
) {}
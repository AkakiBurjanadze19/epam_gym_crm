package com.epam_final_project.dto;

import java.time.LocalDate;

public record TrainingDto(
        String traineeUsername,
        String trainerUsername,
        String name,
        String type,
        LocalDate date,
        int duration
) {
}
package com.epam_final_project.dto.trainer.response;

public record TrainerSummaryDto(
        String username,
        String firstName,
        String lastName,
        String specialization
) {
}
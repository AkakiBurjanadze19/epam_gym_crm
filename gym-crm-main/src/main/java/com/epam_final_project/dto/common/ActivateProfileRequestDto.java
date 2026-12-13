package com.epam_final_project.dto.common;

import jakarta.validation.constraints.NotNull;

public record ActivateProfileRequestDto(
        @NotNull(message = "isActive is required")
        Boolean isActive
) {
}
package com.epam_final_project.dto.auth.request;

import jakarta.validation.constraints.NotBlank;

public record RefreshTokenRequestDto(
        @NotBlank(message = "Refresh token is required")
        String refreshToken
) {

    /** Masks the token, so an accidental log line never contains it. */
    @Override
    public String toString() {
        return "RefreshTokenRequestDto[refreshToken=***]";
    }
}

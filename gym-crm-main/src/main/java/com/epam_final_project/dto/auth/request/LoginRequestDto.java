package com.epam_final_project.dto.auth.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequestDto(
        @NotBlank(message = "Username is required")
        @Size(max = 255, message = "Username must be at most 255 characters")
        String username,

        @NotBlank(message = "Password is required")
        String password
) {

    /** Masks the password, so an accidental log line never contains it. */
    @Override
    public String toString() {
        return "LoginRequestDto[username=" + username + ", password=***]";
    }
}

package com.epam_final_project.dto.auth.request;

import jakarta.validation.constraints.NotBlank;

/** New-password rules: see {@link com.epam_final_project.security.PasswordPolicy}. */
@ValidPasswordChange
public record ChangeLoginRequestDto(
        @NotBlank(message = "Old password is required")
        String oldPassword,

        @NotBlank(message = "New password is required")
        String newPassword
) {

    /** Masks both passwords, so an accidental log line never contains them. */
    @Override
    public String toString() {
        return "ChangeLoginRequestDto[oldPassword=***, newPassword=***]";
    }
}

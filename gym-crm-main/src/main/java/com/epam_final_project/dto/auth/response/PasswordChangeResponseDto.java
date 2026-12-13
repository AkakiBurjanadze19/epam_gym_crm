package com.epam_final_project.dto.auth.response;

/**
 * Body of a successful password change (200). Before, the response had no body; clients that ignore
 * it keep working. {@code reloginRequired} is always true: every session was signed out.
 */
public record PasswordChangeResponseDto(String message, boolean reloginRequired) {

    public static PasswordChangeResponseDto success() {
        return new PasswordChangeResponseDto(
                "Password changed. All sessions were signed out; log in again with the new password.", true);
    }
}

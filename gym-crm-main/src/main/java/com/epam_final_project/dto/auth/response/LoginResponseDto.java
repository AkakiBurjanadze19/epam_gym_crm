package com.epam_final_project.dto.auth.response;

import com.epam_final_project.common.security.UserType;

public record LoginResponseDto(
        String token,
        String refreshToken,
        String tokenType,
        long expiresIn,
        UserType userType
) {
    public LoginResponseDto(String token, String refreshToken, long expiresIn, UserType userType) {
        this(token, refreshToken, "Bearer", expiresIn, userType);
    }

    /** Masks both tokens, so an accidental log line never contains them. */
    @Override
    public String toString() {
        return "LoginResponseDto[token=***, refreshToken=***, tokenType=" + tokenType
                + ", expiresIn=" + expiresIn + ", userType=" + userType + "]";
    }
}

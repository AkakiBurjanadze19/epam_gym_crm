package com.epam_final_project.service;

import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;

public interface AuthService {
    // New JWT-based authentication methods
    /** @param clientIp the caller's address ({@code getRemoteAddr()}), for brute-force protection */
    LoginResponseDto login(LoginRequestDto request, String clientIp);
    LoginResponseDto refreshToken(RefreshTokenRequestDto request);
    /** Revokes the user's refresh tokens and access tokens; {@code accessToken} may be null. */
    void logout(String username, String accessToken);

    /** Changes the password and signs out every session of the user; see {@link PasswordChangeService}. */
    void changeLogin(String username, String oldPassword, String newPassword, String clientIp);
}
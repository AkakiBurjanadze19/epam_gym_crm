package com.epam_final_project.service;

import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;

public interface AuthService {
    // New JWT-based authentication methods
    LoginResponseDto login(LoginRequestDto request);
    LoginResponseDto refreshToken(RefreshTokenRequestDto request);
    void logout(String username);

    // Password change
    void changeLogin(String username, String oldPassword, String newPassword);
}
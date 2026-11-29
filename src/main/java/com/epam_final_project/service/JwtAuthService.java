package com.epam_final_project.service;

import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;

public interface JwtAuthService {
    LoginResponseDto login(LoginRequestDto request);
    LoginResponseDto refreshToken(RefreshTokenRequestDto request);
    void logout(String username);
}
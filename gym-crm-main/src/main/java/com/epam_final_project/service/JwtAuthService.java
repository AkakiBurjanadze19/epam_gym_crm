package com.epam_final_project.service;

import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;

public interface JwtAuthService {
    /** @param clientIp the caller's address, for per-(username, IP) and per-IP failure counting */
    LoginResponseDto login(LoginRequestDto request, String clientIp);
    LoginResponseDto refreshToken(RefreshTokenRequestDto request);
    void logout(String username, String accessToken);
}
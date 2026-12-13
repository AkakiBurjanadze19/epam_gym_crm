package com.epam_final_project.service.impl;

import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.service.AuthService;
import com.epam_final_project.service.JwtAuthService;
import com.epam_final_project.service.PasswordChangeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthServiceImpl implements AuthService {
    private final JwtAuthService jwtAuthService;
    private final PasswordChangeService passwordChangeService;

    public AuthServiceImpl(
            JwtAuthService jwtAuthService,
            PasswordChangeService passwordChangeService
    ) {
        this.jwtAuthService = jwtAuthService;
        this.passwordChangeService = passwordChangeService;
    }

    @Override
    @Transactional
    public LoginResponseDto login(LoginRequestDto request, String clientIp) {
        return jwtAuthService.login(request, clientIp);
    }

    @Override
    @Transactional
    public LoginResponseDto refreshToken(RefreshTokenRequestDto request) {
        return jwtAuthService.refreshToken(request);
    }

    @Override
    @Transactional
    public void logout(String username, String accessToken) {
        jwtAuthService.logout(username, accessToken);
    }

    @Override
    @Transactional
    public void changeLogin(String username, String oldPassword, String newPassword, String clientIp) {
        passwordChangeService.changeLogin(username, oldPassword, newPassword, clientIp);
    }
}
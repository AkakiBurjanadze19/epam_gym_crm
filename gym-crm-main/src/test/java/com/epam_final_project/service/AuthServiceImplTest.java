package com.epam_final_project.service;

import com.epam_final_project.common.security.UserType;
import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class AuthServiceImplTest {

    @Mock
    private JwtAuthService jwtAuthService;

    @Mock
    private PasswordChangeService passwordChangeService;

    @InjectMocks
    private AuthServiceImpl authService;

    private LoginRequestDto loginRequest;
    private RefreshTokenRequestDto refreshTokenRequest;
    private LoginResponseDto expectedResponse;

    @BeforeEach
    public void setUp() {
        loginRequest = new LoginRequestDto("testuser", "password123");

        refreshTokenRequest = new RefreshTokenRequestDto("refresh-token");

        expectedResponse = new LoginResponseDto(
                "access-token",
                "refresh-token",
                "Bearer",
                3600,
                UserType.TRAINEE
        );
    }

    @Test
    public void login_shouldDelegateToJwtAuthService() {
        // Arrange
        when(jwtAuthService.login(loginRequest, "10.0.0.1")).thenReturn(expectedResponse);

        // Act
        LoginResponseDto response = authService.login(loginRequest, "10.0.0.1");

        // Assert
        assertSame(expectedResponse, response);
        verify(jwtAuthService).login(loginRequest, "10.0.0.1");
    }

    @Test
    public void refreshToken_shouldDelegateToJwtAuthService() {
        // Arrange
        when(jwtAuthService.refreshToken(refreshTokenRequest)).thenReturn(expectedResponse);

        // Act
        LoginResponseDto response = authService.refreshToken(refreshTokenRequest);

        // Assert
        assertSame(expectedResponse, response);
        verify(jwtAuthService).refreshToken(refreshTokenRequest);
    }

    @Test
    public void logout_shouldDelegateToJwtAuthService() {
        // Arrange
        doNothing().when(jwtAuthService).logout("testuser", "token");

        // Act
        authService.logout("testuser", "token");

        // Assert
        verify(jwtAuthService).logout("testuser", "token");
    }

    @Test
    public void changeLogin_shouldDelegateToPasswordChangeService() {
        // Arrange
        doNothing().when(passwordChangeService).changeLogin("testuser", "oldpass", "newpass", "10.0.0.1");

        // Act
        authService.changeLogin("testuser", "oldpass", "newpass", "10.0.0.1");

        // Assert
        verify(passwordChangeService).changeLogin("testuser", "oldpass", "newpass", "10.0.0.1");
    }
}
package com.epam_final_project.service;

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
        loginRequest = new LoginRequestDto();
        loginRequest.setUsername("testuser");
        loginRequest.setPassword("password123");

        refreshTokenRequest = new RefreshTokenRequestDto();
        refreshTokenRequest.setRefreshToken("refresh-token");

        expectedResponse = new LoginResponseDto(
                "access-token",
                "refresh-token",
                "Bearer",
                3600,
                com.epam_final_project.security.UserType.TRAINEE
        );
    }

    @Test
    public void login_shouldDelegateToJwtAuthService() {
        // Arrange
        when(jwtAuthService.login(loginRequest)).thenReturn(expectedResponse);

        // Act
        LoginResponseDto response = authService.login(loginRequest);

        // Assert
        assertSame(expectedResponse, response);
        verify(jwtAuthService).login(loginRequest);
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
        doNothing().when(jwtAuthService).logout("testuser");

        // Act
        authService.logout("testuser");

        // Assert
        verify(jwtAuthService).logout("testuser");
    }

    @Test
    public void changeLogin_shouldDelegateToPasswordChangeService() {
        // Arrange
        doNothing().when(passwordChangeService).changeLogin("testuser", "oldpass", "newpass");

        // Act
        authService.changeLogin("testuser", "oldpass", "newpass");

        // Assert
        verify(passwordChangeService).changeLogin("testuser", "oldpass", "newpass");
    }
}
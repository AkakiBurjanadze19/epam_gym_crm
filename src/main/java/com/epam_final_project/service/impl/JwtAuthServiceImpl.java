package com.epam_final_project.service.impl;

import com.epam_final_project.config.JwtService;
import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.security.GymUserDetailsService;
import com.epam_final_project.security.LoginAttemptService;
import com.epam_final_project.security.UserType;
import com.epam_final_project.service.JwtAuthService;
import com.epam_final_project.service.RefreshTokenService;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

@Service
public class JwtAuthServiceImpl implements JwtAuthService {
    private final TrainerDao trainerDao;
    private final BusinessMetrics businessMetrics;
    private final JwtService jwtService;
    private final GymUserDetailsService userDetailsService;
    private final LoginAttemptService loginAttemptService;
    private final RefreshTokenService refreshTokenService;

    public JwtAuthServiceImpl(
            TrainerDao trainerDao,
            BusinessMetrics businessMetrics,
            JwtService jwtService,
            GymUserDetailsService userDetailsService,
            LoginAttemptService loginAttemptService,
            RefreshTokenService refreshTokenService
    ) {
        this.trainerDao = trainerDao;
        this.businessMetrics = businessMetrics;
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
        this.loginAttemptService = loginAttemptService;
        this.refreshTokenService = refreshTokenService;
    }

    @Override
    @Transactional
    public LoginResponseDto login(LoginRequestDto request) {
        String username = request.getUsername();
        String password = request.getPassword();

        // Check if account is locked
        if (loginAttemptService.isLocked(username)) {
            throw new IllegalStateException("Account is locked. Try again later.");
        }

        // Verify password (with migration from plain text to BCrypt)
        boolean valid = userDetailsService.verifyAndMigratePassword(username, password);

        if (!valid) {
            loginAttemptService.recordFailedAttempt(username);
            if (businessMetrics != null) {
                businessMetrics.incrementAuthFailure();
            }
            throw new IllegalArgumentException("Invalid username or password");
        }

        // Successful login - reset failed attempts
        loginAttemptService.resetFailedAttempts(username);

        // Load user details and generate tokens
        UserDetails userDetails = userDetailsService.loadUserByUsername(username);
        String token = jwtService.generateToken(userDetails);
        String refreshToken = jwtService.generateRefreshToken(userDetails);

        // Store refresh token hash in database for secure rotation
        String refreshTokenHash = refreshTokenService.hashToken(refreshToken);
        long refreshExpiryMs = jwtService.getExpirationMs() * 7; // refresh token expires in 7 days
        refreshTokenService.storeRefreshToken(refreshTokenHash, username,
                java.time.LocalDateTime.now().plus(Duration.ofMillis(refreshExpiryMs)));

        // Determine user type
        UserType userType = UserType.TRAINEE;
        if (trainerDao.findByUsername(username).isPresent()) {
            userType = UserType.TRAINER;
        }

        if (businessMetrics != null) {
            businessMetrics.incrementAuthSuccess();
        }

        return new LoginResponseDto(
                token,
                refreshToken,
                "Bearer",
                jwtService.getExpirationMs() / 1000,
                userType
        );
    }

    @Override
    @Transactional
    public LoginResponseDto refreshToken(RefreshTokenRequestDto request) {
        String refreshToken = request.getRefreshToken();

        try {
            // Validate refresh token type
            if (!jwtService.isRefreshToken(refreshToken)) {
                throw new IllegalArgumentException("Invalid refresh token");
            }

            String username = jwtService.extractUsername(refreshToken);
            UserDetails userDetails = userDetailsService.loadUserByUsername(username);

            if (!jwtService.isTokenValid(refreshToken, userDetails)) {
                throw new IllegalArgumentException("Refresh token expired or invalid");
            }

            // Secure refresh token rotation: validate and rotate
            String refreshTokenHash = refreshTokenService.hashToken(refreshToken);
            var validTokenOpt = refreshTokenService.validateAndRotate(refreshTokenHash, username);

            if (validTokenOpt.isEmpty()) {
                throw new IllegalArgumentException("Refresh token revoked or reused - please login again");
            }

            // Generate new access token and refresh token
            String newToken = jwtService.generateToken(userDetails);
            String newRefreshToken = jwtService.generateRefreshToken(userDetails);

            // Store new refresh token hash
            String newRefreshTokenHash = refreshTokenService.hashToken(newRefreshToken);
            long refreshExpiryMs = jwtService.getExpirationMs() * 7; // refresh token expires in 7 days
            refreshTokenService.storeRefreshToken(newRefreshTokenHash, username,
                    java.time.LocalDateTime.now().plus(Duration.ofMillis(refreshExpiryMs)));

            UserType userType = UserType.TRAINEE;
            if (trainerDao.findByUsername(username).isPresent()) {
                userType = UserType.TRAINER;
            }

            return new LoginResponseDto(
                    newToken,
                    newRefreshToken,
                    "Bearer",
                    jwtService.getExpirationMs() / 1000,
                    userType
            );

        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid refresh token: " + e.getMessage());
        }
    }

    @Override
    @Transactional
    public void logout(String username) {
        refreshTokenService.revokeAllForUser(username);
        loginAttemptService.resetFailedAttempts(username);
    }
}
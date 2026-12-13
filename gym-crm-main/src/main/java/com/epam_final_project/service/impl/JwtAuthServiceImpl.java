package com.epam_final_project.service.impl;

import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.common.security.UserType;
import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.exception.TooManyRequestsException;
import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.security.AccessTokenRevocationService;
import com.epam_final_project.security.GymUserDetailsService;
import com.epam_final_project.security.LoginAttemptService;
import com.epam_final_project.service.JwtAuthService;
import com.epam_final_project.service.RefreshTokenService;
import io.jsonwebtoken.JwtException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

@Service
public class JwtAuthServiceImpl implements JwtAuthService {
    private static final Logger log = LoggerFactory.getLogger(JwtAuthServiceImpl.class);
    private static final String REVOKED_OR_REUSED = "Refresh token revoked or reused - please login again";

    private final TrainerDao trainerDao;
    private final BusinessMetrics businessMetrics;
    private final JwtService jwtService;
    private final GymUserDetailsService userDetailsService;
    private final LoginAttemptService loginAttemptService;
    private final RefreshTokenService refreshTokenService;
    private final AccessTokenRevocationService accessTokenRevocationService;

    public JwtAuthServiceImpl(
            TrainerDao trainerDao,
            BusinessMetrics businessMetrics,
            JwtService jwtService,
            GymUserDetailsService userDetailsService,
            LoginAttemptService loginAttemptService,
            RefreshTokenService refreshTokenService,
            AccessTokenRevocationService accessTokenRevocationService
    ) {
        this.trainerDao = trainerDao;
        this.businessMetrics = businessMetrics;
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
        this.loginAttemptService = loginAttemptService;
        this.refreshTokenService = refreshTokenService;
        this.accessTokenRevocationService = accessTokenRevocationService;
    }

    @Override
    @Transactional
    public LoginResponseDto login(LoginRequestDto request, String clientIp) {
        String username = request.username();
        String password = request.password();

        // Locked (username, IP) pair or IP: 429 before the password is even checked
        loginAttemptService.checkNotLocked(username, clientIp);

        // Verify password (with migration from plain text to BCrypt)
        boolean valid = userDetailsService.verifyAndMigratePassword(username, password);

        if (!valid) {
            loginAttemptService.recordFailure(username, clientIp);
            if (businessMetrics != null) {
                businessMetrics.incrementAuthFailure();
            }
            throw new IllegalArgumentException("Invalid username or password");
        }

        // Successful login - reset the failures of this (username, IP) pair
        loginAttemptService.recordSuccess(username, clientIp);

        // Right after a password change or account deletion every token issued is revoked until the
        // inclusive cutoff has passed (1-2 s): refuse instead of handing out a token that is already dead
        long waitSeconds = accessTokenRevocationService.secondsUntilNewTokensAccepted(username);
        if (waitSeconds > 0) {
            throw new TooManyRequestsException(
                    "All sessions of this account were just signed out. Log in again in a moment.", waitSeconds);
        }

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
        String refreshToken = request.refreshToken();

        try {
            // Validate refresh token type (false for malformed, forged and expired tokens as well)
            if (!jwtService.isRefreshToken(refreshToken)) {
                throw new RefreshTokenRejectedException("Malformed, expired or not a refresh token");
            }

            String username = jwtService.extractUsername(refreshToken);
            UserDetails userDetails = userDetailsService.loadUserByUsername(username);

            if (!jwtService.isTokenValid(refreshToken, userDetails)) {
                throw new RefreshTokenRejectedException("Refresh token expired or invalid");
            }

            // A token issued before the user's cutoff belongs to a session that was ended on purpose
            // (logout, or a deleted account whose username was reused). Reject it here, before reuse
            // detection, so replaying it cannot revoke the tokens of the current account or session.
            if (accessTokenRevocationService.isRevoked(null, username, jwtService.extractIssuedAt(refreshToken))) {
                throw new RefreshTokenRejectedException(REVOKED_OR_REUSED);
            }

            // Secure refresh token rotation: validate and rotate
            String refreshTokenHash = refreshTokenService.hashToken(refreshToken);
            var validTokenOpt = refreshTokenService.validateAndRotate(refreshTokenHash, username);

            if (validTokenOpt.isEmpty()) {
                throw new RefreshTokenRejectedException(REVOKED_OR_REUSED);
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

        } catch (RefreshTokenRejectedException e) {
            throw new IllegalArgumentException("Invalid refresh token: " + e.getMessage(), e);
        } catch (IllegalArgumentException | JwtException | UsernameNotFoundException e) {
            // Client-side problems only (malformed/expired/forged token, unknown user) -> 400, with a
            // fixed message: library messages (parser details, server clock, lookups) are not echoed.
            // Anything else (e.g. a database error) propagates to the global handler as a 500
            // with a generic message, so internal details never reach the response body.
            log.debug("Refresh token rejected: {}", e.getMessage());
            throw new IllegalArgumentException("Invalid refresh token: Malformed, expired or unknown token", e);
        }
    }

    /**
     * Revokes all of the user's refresh and access tokens. Failed-login counters are left alone: logging
     * out only proves possession of a token, not of the password, so it must not clear a password-guessing
     * count (a successful login or password change clears the caller's (username, IP) counter).
     */
    @Override
    @Transactional
    public void logout(String username, String accessToken) {
        refreshTokenService.revokeAllForUser(username);
        accessTokenRevocationService.revokeAll(username, accessToken);
    }

    /** A refresh token we rejected ourselves; its message is safe to show. */
    private static final class RefreshTokenRejectedException extends RuntimeException {
        RefreshTokenRejectedException(String message) {
            super(message);
        }
    }
}
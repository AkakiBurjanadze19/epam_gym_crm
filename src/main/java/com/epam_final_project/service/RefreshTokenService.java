package com.epam_final_project.service;

import com.epam_final_project.domain.RefreshToken;

import java.time.LocalDateTime;
import java.util.Optional;

public interface RefreshTokenService {
    String hashToken(String token);

    void storeRefreshToken(String tokenHash, String username, LocalDateTime expiry);

    Optional<RefreshToken> validateAndRotate(String tokenHash, String username);

    void revokeAllForUser(String username);

    void cleanupExpired();
}
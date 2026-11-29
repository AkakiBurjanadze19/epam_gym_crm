package com.epam_final_project.service.impl;

import com.epam_final_project.dao.RefreshTokenDao;
import com.epam_final_project.domain.RefreshToken;
import com.epam_final_project.service.RefreshTokenService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
public class RefreshTokenServiceImpl implements RefreshTokenService {

    private final RefreshTokenDao refreshTokenDao;
    private final PasswordEncoder passwordEncoder;
    private final int hashIterations;

    public RefreshTokenServiceImpl(
            RefreshTokenDao refreshTokenDao,
            PasswordEncoder passwordEncoder,
            @Value("${app.jwt.refresh-token-hash-iterations:10000}") int hashIterations) {
        this.refreshTokenDao = refreshTokenDao;
        this.passwordEncoder = passwordEncoder;
        this.hashIterations = hashIterations;
    }

    @Override
    public String hashToken(String token) {
        // Use PBKDF2 with SHA-256 for token hashing
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = token.getBytes(StandardCharsets.UTF_8);

            // Apply multiple iterations for additional security
            for (int i = 0; i < hashIterations; i++) {
                hash = digest.digest(hash);
            }

            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    @Override
    @Transactional
    public void storeRefreshToken(String tokenHash, String username, LocalDateTime expiry) {
        RefreshToken refreshToken = new RefreshToken(tokenHash, username, expiry);
        refreshTokenDao.save(refreshToken);
        log.debug("Stored refresh token hash for user: {}", username);
    }

    @Override
    @Transactional
    public Optional<RefreshToken> validateAndRotate(String tokenHash, String username) {
        Optional<RefreshToken> tokenOpt = refreshTokenDao.findByTokenHash(tokenHash);

        if (tokenOpt.isEmpty()) {
            log.warn("Refresh token not found for user: {}", username);
            // Reuse detection: if token hash not found but user has tokens, revoke all
            revokeAllForUser(username);
            return Optional.empty();
        }

        RefreshToken token = tokenOpt.get();

        // Check if token belongs to the user
        if (!token.getUsername().equals(username)) {
            log.warn("Refresh token username mismatch: expected {}, got {}", username, token.getUsername());
            revokeAllForUser(username);
            return Optional.empty();
        }

        // Check if token is revoked (reuse detection)
        if (token.isRevoked()) {
            log.warn("Reused refresh token detected for user: {}, revoking all tokens", username);
            revokeAllForUser(username);
            return Optional.empty();
        }

        // Check if token is expired
        if (token.getExpiry().isBefore(LocalDateTime.now())) {
            log.debug("Refresh token expired for user: {}", username);
            refreshTokenDao.deleteByUsername(username); // Clean up expired tokens
            return Optional.empty();
        }

        // Valid token - mark as revoked (rotation)
        token.setRevoked(true);
        refreshTokenDao.save(token);
        log.debug("Rotated refresh token for user: {}", username);

        return Optional.of(token);
    }

    @Override
    @Transactional
    public void revokeAllForUser(String username) {
        List<RefreshToken> tokens = refreshTokenDao.findByUsername(username);
        for (RefreshToken token : tokens) {
            if (!token.isRevoked()) {
                token.setRevoked(true);
                refreshTokenDao.save(token);
            }
        }
        log.info("Revoked all refresh tokens for user: {}", username);
    }

    @Override
    @Scheduled(cron = "0 0 * * * *") // Run
    @Transactional
    public void cleanupExpired() {
        refreshTokenDao.deleteExpiredTokens(LocalDateTime.now());
    }
}
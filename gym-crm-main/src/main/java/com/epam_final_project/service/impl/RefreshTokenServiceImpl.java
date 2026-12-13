package com.epam_final_project.service.impl;

import com.epam_final_project.dao.RefreshTokenDao;
import com.epam_final_project.domain.RefreshToken;
import com.epam_final_project.service.RefreshTokenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

@Service
public class RefreshTokenServiceImpl implements RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenServiceImpl.class);

    private final RefreshTokenDao refreshTokenDao;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate requiresNewTransaction;
    private final int hashIterations;

    public RefreshTokenServiceImpl(
            RefreshTokenDao refreshTokenDao,
            PasswordEncoder passwordEncoder,
            PlatformTransactionManager transactionManager,
            @Value("${app.jwt.refresh-token-hash-iterations:10000}") int hashIterations) {
        this.refreshTokenDao = refreshTokenDao;
        this.passwordEncoder = passwordEncoder;
        this.requiresNewTransaction = new TransactionTemplate(transactionManager);
        this.requiresNewTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.hashIterations = hashIterations;
    }

    @Override
    public String hashToken(String token) {
        // Iterated SHA-256 (plain MessageDigest, not PBKDF2). The token is a high-entropy signed JWT,
        // so the hash only has to keep stored values from being usable as tokens; no salt is needed
        // and the result must be deterministic so it can be looked up.
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = token.getBytes(StandardCharsets.UTF_8);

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

    /**
     * Validates the presented refresh token and revokes it (rotation).
     * <p>
     * Runs inside the caller's refresh transaction, so the rotation and the storing of the new token
     * commit together. When this returns empty the caller fails the request (400) and that
     * transaction rolls back; the reactions to a bad token (revoking every token of the user on
     * reuse, deleting tokens on expiry) therefore run in their own {@code REQUIRES_NEW} transaction
     * and stay committed. {@code noRollbackFor} on the caller was not used: an exception from any
     * other {@code @Transactional} participant (e.g. an unknown user) would still mark the shared
     * transaction rollback-only and turn the 400 into an {@code UnexpectedRollbackException}.
     */
    @Override
    @Transactional
    public Optional<RefreshToken> validateAndRotate(String tokenHash, String username) {
        Optional<RefreshToken> tokenOpt = refreshTokenDao.findByTokenHash(tokenHash);

        if (tokenOpt.isEmpty()) {
            log.warn("Refresh token not found for user: {}", username);
            // Reuse detection: if token hash not found but user has tokens, revoke all
            revokeAllForUserCommitted(username);
            return Optional.empty();
        }

        RefreshToken token = tokenOpt.get();

        // Check if token belongs to the user
        if (!token.getUsername().equals(username)) {
            log.warn("Refresh token username mismatch: expected {}, got {}", username, token.getUsername());
            revokeAllForUserCommitted(username);
            return Optional.empty();
        }

        // Check if token is revoked (reuse detection)
        if (token.isRevoked()) {
            log.warn("Reused refresh token detected for user: {}, revoking all tokens", username);
            revokeAllForUserCommitted(username);
            return Optional.empty();
        }

        // Check if token is expired
        if (token.getExpiry().isBefore(LocalDateTime.now())) {
            log.debug("Refresh token expired for user: {}", username);
            // Clean up expired tokens
            requiresNewTransaction.executeWithoutResult(status -> refreshTokenDao.deleteByUsername(username));
            return Optional.empty();
        }

        // Valid token - revoke it (rotation). The check above read a snapshot; the conditional UPDATE
        // is what decides: if a concurrent refresh with the same token got there first, 0 rows change
        // and this request is treated as reuse.
        if (refreshTokenDao.revokeIfActive(tokenHash) != 1) {
            log.warn("Concurrent reuse of refresh token detected for user: {}, revoking all tokens", username);
            revokeAllForUserCommitted(username);
            return Optional.empty();
        }
        token.setRevoked(true);
        log.debug("Rotated refresh token for user: {}", username);

        return Optional.of(token);
    }

    /** Revokes all of the user's tokens in a transaction of its own, so a later rollback can't undo it. */
    private void revokeAllForUserCommitted(String username) {
        requiresNewTransaction.executeWithoutResult(status -> revokeAllForUser(username));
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
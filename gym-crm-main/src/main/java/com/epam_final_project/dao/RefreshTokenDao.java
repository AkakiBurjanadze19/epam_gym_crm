package com.epam_final_project.dao;

import com.epam_final_project.domain.RefreshToken;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RefreshTokenDao {
    void save(RefreshToken refreshToken);

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    List<RefreshToken> findByUsername(String username);

    /**
     * Atomically marks the token as revoked if it is still active (compare-and-set).
     *
     * @return the number of rows updated: 1 if this caller revoked it, 0 if it was already revoked or unknown
     */
    int revokeIfActive(String tokenHash);

    void deleteByUsername(String username);

    void deleteExpiredTokens(LocalDateTime now);
}
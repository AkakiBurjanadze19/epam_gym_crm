package com.epam_final_project.dao;

import com.epam_final_project.domain.RefreshToken;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RefreshTokenDao {
    void save(RefreshToken refreshToken);

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    List<RefreshToken> findByUsername(String username);

    void deleteByUsername(String username);

    void deleteExpiredTokens(LocalDateTime now);
}
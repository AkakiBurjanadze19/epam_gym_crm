package com.epam_final_project.repository;

import com.epam_final_project.domain.RevokedAccessToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

public interface RevokedAccessTokenRepository extends JpaRepository<RevokedAccessToken, String> {

    @Modifying
    @Transactional
    @Query("DELETE FROM RevokedAccessToken t WHERE t.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);
}

package com.epam_final_project.repository;

import com.epam_final_project.domain.AccessTokenCutoff;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

public interface AccessTokenCutoffRepository extends JpaRepository<AccessTokenCutoff, String> {

    @Modifying
    @Transactional
    @Query("DELETE FROM AccessTokenCutoff c WHERE c.revokedBefore < :threshold")
    int deleteOlderThan(@Param("threshold") Instant threshold);
}

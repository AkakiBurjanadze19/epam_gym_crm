package com.epam_final_project.security;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface LoginIpAttemptRepository extends JpaRepository<LoginIpAttempt, String> {

    /** Row lock, so concurrent failures from the same IP are counted one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM LoginIpAttempt a WHERE a.ipAddress = :ipAddress")
    Optional<LoginIpAttempt> findForUpdate(@Param("ipAddress") String ipAddress);

    /** Deletes rows whose lock has run out, or whose window has passed without a lock. */
    @Modifying
    @Transactional
    @Query("DELETE FROM LoginIpAttempt a WHERE (a.lockedUntil IS NOT NULL AND a.lockedUntil <= :now)"
            + " OR (a.lockedUntil IS NULL AND a.windowStart <= :windowStartedBefore)")
    int deleteExpired(@Param("now") Instant now, @Param("windowStartedBefore") Instant windowStartedBefore);
}

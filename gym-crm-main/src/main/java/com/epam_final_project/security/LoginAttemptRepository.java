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
public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, Long> {

    Optional<LoginAttempt> findByUsernameAndIpAddress(String username, String ipAddress);

    /** Row lock, so concurrent failures for the same key are counted one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM LoginAttempt a WHERE a.username = :username AND a.ipAddress = :ipAddress")
    Optional<LoginAttempt> findForUpdate(@Param("username") String username, @Param("ipAddress") String ipAddress);

    @Modifying
    @Transactional
    @Query("DELETE FROM LoginAttempt a WHERE a.username = :username AND a.ipAddress = :ipAddress")
    int deleteByUsernameAndIpAddress(@Param("username") String username, @Param("ipAddress") String ipAddress);

    @Modifying
    @Transactional
    @Query("DELETE FROM LoginAttempt a WHERE a.username = :username")
    int deleteByUsername(@Param("username") String username);

    /** Deletes rows whose lock has run out, or whose window has passed without a lock. */
    @Modifying
    @Transactional
    @Query("DELETE FROM LoginAttempt a WHERE (a.lockedUntil IS NOT NULL AND a.lockedUntil <= :now)"
            + " OR (a.lockedUntil IS NULL AND a.windowStart <= :windowStartedBefore)")
    int deleteExpired(@Param("now") Instant now, @Param("windowStartedBefore") Instant windowStartedBefore);
}

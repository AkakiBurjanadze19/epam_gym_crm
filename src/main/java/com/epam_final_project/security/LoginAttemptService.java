package com.epam_final_project.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class LoginAttemptService {

    private static final int DEFAULT_MAX_ATTEMPTS = 3;
    private static final int DEFAULT_LOCKOUT_MINUTES = 5;
    private static final int MAX_RETRIES = 3;

    private final LoginAttemptRepository loginAttemptRepository;
    private final int maxAttempts;
    private final int lockoutMinutes;

    public LoginAttemptService(
            LoginAttemptRepository loginAttemptRepository,
            @Value("${app.security.max-failed-attempts:3}") int maxAttempts,
            @Value("${app.security.lockout-duration-minutes:5}") int lockoutMinutes
    ) {
        this.loginAttemptRepository = loginAttemptRepository;
        this.maxAttempts = maxAttempts;
        this.lockoutMinutes = lockoutMinutes;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailedAttempt(String username) {
        int retries = 0;
        while (retries < MAX_RETRIES) {
            try {
                doRecordFailedAttempt(username);
                return;
            } catch (OptimisticLockingFailureException e) {
                retries++;
                if (retries >= MAX_RETRIES) {
                    throw new IllegalStateException("Failed to record login attempt after " + MAX_RETRIES + " retries", e);
                }
                // Brief pause before retry
                try {
                    Thread.sleep(10 * retries);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted during retry", ie);
                }
            }
        }
    }

    private void doRecordFailedAttempt(String username) {
        LoginAttempt attempt = loginAttemptRepository.findByUsername(username)
                .orElse(new LoginAttempt(username));

        attempt.setFailedAttempts(attempt.getFailedAttempts() + 1);
        attempt.setLastAttempt(LocalDateTime.now());

        if (attempt.getFailedAttempts() >= maxAttempts) {
            attempt.setLockedUntil(LocalDateTime.now().plusMinutes(lockoutMinutes));
        }

        loginAttemptRepository.save(attempt);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void resetFailedAttempts(String username) {
        loginAttemptRepository.deleteByUsername(username);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public boolean isLocked(String username) {
        return loginAttemptRepository.findByUsername(username)
                .map(attempt -> {
                    if (attempt.getLockedUntil() != null && attempt.getLockedUntil().isAfter(LocalDateTime.now())) {
                        return true;
                    }
                    // Unlock if lockout period has expired
                    if (attempt.getLockedUntil() != null && attempt.getLockedUntil().isBefore(LocalDateTime.now())) {
                        unlockIfExpired(username);
                    }
                    return false;
                })
                .orElse(false);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void unlockIfExpired(String username) {
        loginAttemptRepository.findByUsername(username).ifPresent(attempt -> {
            if (attempt.getLockedUntil() != null && attempt.getLockedUntil().isBefore(LocalDateTime.now())) {
                attempt.setFailedAttempts(0);
                attempt.setLockedUntil(null);
                loginAttemptRepository.save(attempt);
            }
        });
    }

    public int getRemainingAttempts(String username) {
        return loginAttemptRepository.findByUsername(username)
                .map(attempt -> Math.max(0, maxAttempts - attempt.getFailedAttempts()))
                .orElse(maxAttempts);
    }

    public LocalDateTime getLockoutUntil(String username) {
        return loginAttemptRepository.findByUsername(username)
                .map(LoginAttempt::getLockedUntil)
                .orElse(null);
    }
}
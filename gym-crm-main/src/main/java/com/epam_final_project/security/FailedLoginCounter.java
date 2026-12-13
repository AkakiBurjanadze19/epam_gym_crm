package com.epam_final_project.security;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

import java.time.Duration;
import java.time.Instant;

/**
 * Failures counted in a fixed window that starts with the first failure. Reaching the maximum locks
 * the key for one window length. Once the window has passed (or the lock has run out) the counter
 * starts over, and the row may be purged.
 */
@MappedSuperclass
public abstract class FailedLoginCounter {

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "window_start", nullable = false)
    private Instant windowStart;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    protected FailedLoginCounter() {
    }

    protected FailedLoginCounter(Instant now) {
        this.windowStart = now;
    }

    /** Counts one failure at {@code now} and locks for {@code window} when {@code maxFailures} is reached. */
    void registerFailure(Instant now, int maxFailures, Duration window) {
        if (isExpired(now, window)) {
            failedAttempts = 0;
            windowStart = now;
            lockedUntil = null;
        }
        failedAttempts++;
        if (failedAttempts >= maxFailures) {
            lockedUntil = now.plus(window);
        }
    }

    /** The end of the current lock, or {@code null} if the key is not locked at {@code now}. */
    Instant activeLockUntil(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now) ? lockedUntil : null;
    }

    boolean isExpired(Instant now, Duration window) {
        return lockedUntil != null
                ? !lockedUntil.isAfter(now)
                : !windowStart.plus(window).isAfter(now);
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public Instant getWindowStart() {
        return windowStart;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    void setWindowStart(Instant windowStart) {
        this.windowStart = windowStart;
    }

    void setLockedUntil(Instant lockedUntil) {
        this.lockedUntil = lockedUntil;
    }
}

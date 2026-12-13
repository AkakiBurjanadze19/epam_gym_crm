package com.epam_final_project.exception;

/**
 * The caller has to wait before trying again: too many failed login or password-change attempts, or
 * a login in the second in which all of the user's sessions were revoked. Mapped to 429 with a
 * {@code Retry-After} header; the message is shown to the client and must stay generic (it must not
 * reveal whether the username exists).
 */
public class TooManyRequestsException extends RuntimeException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(String message, long retryAfterSeconds) {
        super(message);
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    /** Whole seconds until a new attempt can succeed (at least 1). */
    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}

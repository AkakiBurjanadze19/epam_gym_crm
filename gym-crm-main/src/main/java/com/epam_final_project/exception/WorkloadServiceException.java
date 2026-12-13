package com.epam_final_project.exception;

import java.util.Set;

/**
 * A call to the trainer workload service failed. {@link #getStatus()} is the HTTP status the
 * service answered with, or {@code null} when no response arrived (connection refused, timeout,
 * no instance registered in Eureka, ...).
 */
public class WorkloadServiceException extends RuntimeException {

    /** Client errors that won't go away by sending the same request again. */
    private static final Set<Integer> PERMANENT_STATUSES = Set.of(400, 404, 409, 422);

    private final Integer status;

    public WorkloadServiceException(String message) {
        this(message, null, null);
    }

    public WorkloadServiceException(String message, Throwable cause) {
        this(message, null, cause);
    }

    public WorkloadServiceException(String message, Integer status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public Integer getStatus() {
        return status;
    }

    /**
     * True when the service rejected the request itself (400, 404, 409, 422): retrying can't help.
     * Everything else (5xx, 401/403, 429, no response) is treated as transient.
     */
    public boolean isPermanent() {
        return status != null && PERMANENT_STATUSES.contains(status);
    }
}

package com.epam_final_project.exception;

/**
 * Reading a trainer's workload summary from the trainer workload service (REST) failed. {@link #getStatus()} is the HTTP status the
 * service answered with, or {@code null} when no response arrived (connection refused, timeout,
 * no instance registered in Eureka, ...).
 */
public class WorkloadServiceException extends RuntimeException {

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
}

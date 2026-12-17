package com.epam_final_project.trainerworkload.exception;

import org.springframework.dao.OptimisticLockingFailureException;

/**
 * A trainer's document kept changing under a notification (other consumers updating the same trainer) for every
 * allowed attempt. The listener rethrows it, so ActiveMQ redelivers the message later.
 */
public class WorkloadUpdateConflictException extends OptimisticLockingFailureException {

    public WorkloadUpdateConflictException(String trainerUsername, int attempts) {
        super("Trainer " + trainerUsername + " document changed concurrently on all " + attempts + " attempts");
    }
}

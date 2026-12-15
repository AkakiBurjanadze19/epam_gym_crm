package com.epam_final_project.trainerworkload.messaging;

/**
 * A message on the workload queue that can never be processed, however often it is delivered. The listener
 * moves it to the dead letter queue at once instead of letting the broker redeliver it.
 */
public class InvalidWorkloadMessageException extends RuntimeException {

    private final DeadLetterReason reason;

    public InvalidWorkloadMessageException(DeadLetterReason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public DeadLetterReason getReason() {
        return reason;
    }
}

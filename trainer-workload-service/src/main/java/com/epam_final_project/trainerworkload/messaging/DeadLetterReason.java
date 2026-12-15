package com.epam_final_project.trainerworkload.messaging;

/** Why a message was moved to the dead letter queue (JMS property {@code dlqReason}, metric tag {@code reason}). */
public enum DeadLetterReason {
    /** Neither text nor bytes (e.g. a MapMessage). */
    UNSUPPORTED_PAYLOAD,
    /** The {@code _type} property names another message type. */
    UNKNOWN_TYPE,
    /** The body is not JSON of the expected shape (syntax error, wrong value type, unknown action type). */
    MALFORMED_JSON,
    /** Valid JSON, but a required field is missing or out of range (Bean Validation). */
    VALIDATION_FAILED,
    /** Processing kept failing (e.g. database unavailable) until the last allowed delivery. */
    RETRIES_EXHAUSTED
}

package com.epam_final_project.exception;

/**
 * The request conflicts with existing data (e.g. the name is already taken by another kind of user).
 * Mapped to 409; the message is shown to the client, so it must not contain internal details.
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}

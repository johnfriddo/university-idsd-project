package it.unict.isd.solar.service;

/**
 * The request is valid but clashes with the current state: a reading already exists at that time, there is no
 * correction to undo, or a request id was already used for a different request. Answered with 409.
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}

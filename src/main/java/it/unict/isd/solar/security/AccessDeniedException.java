package it.unict.isd.solar.security;

/** The client is authenticated, but its role lacks the permission required. Answered with 403 Forbidden. */
public class AccessDeniedException extends RuntimeException {

    public AccessDeniedException(String message) {
        super(message);
    }
}

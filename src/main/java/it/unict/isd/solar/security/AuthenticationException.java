package it.unict.isd.solar.security;

/**
 * The client did not prove who it is: wrong credentials at login, or a missing, expired or tampered token.
 * Answered with 401 Unauthorized.
 */
public class AuthenticationException extends RuntimeException {

    public AuthenticationException(String message) {
        super(message);
    }

    public AuthenticationException(String message, Throwable cause) {
        super(message, cause);
    }
}

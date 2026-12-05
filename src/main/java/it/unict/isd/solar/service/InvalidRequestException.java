package it.unict.isd.solar.service;

/**
 * A request whose parameters are well formed but not acceptable, such as a ranking limit out of range or the best
 * month asked for a single month. Answered with 400.
 */
public class InvalidRequestException extends IllegalArgumentException {

    public InvalidRequestException(String message) {
        super(message);
    }
}

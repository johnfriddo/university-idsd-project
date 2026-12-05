package it.unict.isd.solar.facade;

import it.unict.isd.solar.domain.InvalidPeriodException;
import it.unict.isd.solar.dto.ErrorDto;
import it.unict.isd.solar.security.AccessDeniedException;
import it.unict.isd.solar.security.AuthenticationException;
import it.unict.isd.solar.service.ConflictException;
import it.unict.isd.solar.service.InvalidRequestException;
import it.unict.isd.solar.service.NotFoundException;
import java.time.Instant;

/**
 * Turns the exceptions of the server into the error the client receives. It is shared by the REST error handler
 * and the Batch Processor, so a request fails in the same way whether it is sent alone or inside a batch.
 */
public final class ErrorTranslator {

    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String UNAUTHORIZED = "UNAUTHORIZED";
    public static final String FORBIDDEN = "FORBIDDEN";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String CONFLICT = "CONFLICT";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";
    public static final String UNEXPECTED_ERROR_MESSAGE = "Unexpected error";

    private ErrorTranslator() {
    }

    /** Whether the exception is one of the expected failures that {@link #toErrorDto} explains to the client. */
    public static boolean isKnown(Throwable e) {
        return e instanceof InvalidPeriodException || e instanceof InvalidRequestException
                || e instanceof AuthenticationException || e instanceof AccessDeniedException
                || e instanceof NotFoundException || e instanceof ConflictException;
    }

    /** The error for the client; an unknown exception becomes a 500 without internal details. */
    public static ErrorDto toErrorDto(Throwable e) {
        return switch (e) {
            case InvalidPeriodException invalid -> error(400, VALIDATION_ERROR, invalid.getMessage());
            case InvalidRequestException invalid -> error(400, VALIDATION_ERROR, invalid.getMessage());
            case AuthenticationException unauthenticated -> error(401, UNAUTHORIZED, unauthenticated.getMessage());
            case AccessDeniedException denied -> error(403, FORBIDDEN, denied.getMessage());
            case NotFoundException notFound -> error(404, NOT_FOUND, notFound.getMessage());
            case ConflictException conflict -> error(409, CONFLICT, conflict.getMessage());
            default -> error(500, INTERNAL_ERROR, UNEXPECTED_ERROR_MESSAGE);
        };
    }

    public static ErrorDto error(int status, String code, String message) {
        return new ErrorDto(status, code, message, Instant.now());
    }
}

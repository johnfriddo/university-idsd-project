package it.unict.isd.solar.api;

import it.unict.isd.solar.domain.InvalidPeriodException;
import it.unict.isd.solar.dto.ErrorDto;
import it.unict.isd.solar.service.PeriodNotFoundException;
import java.time.Instant;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Turns every error into a response with the same JSON format ({@link ErrorDto}) and the right HTTP status, in
 * one place: controllers and facade only throw exceptions.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    static final String NOT_FOUND = "NOT_FOUND";
    static final String METHOD_NOT_ALLOWED = "METHOD_NOT_ALLOWED";
    static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    @ExceptionHandler(InvalidPeriodException.class)
    ResponseEntity<ErrorDto> invalidPeriod(InvalidPeriodException e) {
        return error(HttpStatus.BAD_REQUEST, VALIDATION_ERROR, e.getMessage());
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ErrorDto> invalidParameter(HandlerMethodValidationException e) {
        String message = e.getParameterValidationResults().stream()
                .map(result -> "Parameter '" + result.getMethodParameter().getParameterName() + "' "
                        + result.getResolvableErrors().stream()
                                .map(error -> error.getDefaultMessage())
                                .collect(Collectors.joining(", ")))
                .collect(Collectors.joining("; "));
        return error(HttpStatus.BAD_REQUEST, VALIDATION_ERROR, message);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorDto> malformedParameter(MethodArgumentTypeMismatchException e) {
        return error(HttpStatus.BAD_REQUEST, VALIDATION_ERROR,
                "Parameter '" + e.getName() + "' has an invalid value: '" + e.getValue() + "'");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ErrorDto> missingParameter(MissingServletRequestParameterException e) {
        return error(HttpStatus.BAD_REQUEST, VALIDATION_ERROR,
                "Missing parameter '" + e.getParameterName() + "'");
    }

    @ExceptionHandler(PeriodNotFoundException.class)
    ResponseEntity<ErrorDto> periodNotFound(PeriodNotFoundException e) {
        return error(HttpStatus.NOT_FOUND, NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ErrorDto> unknownPath(NoResourceFoundException e) {
        return error(HttpStatus.NOT_FOUND, NOT_FOUND, "No resource at /" + e.getResourcePath());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ErrorDto> methodNotAllowed(HttpRequestMethodNotSupportedException e) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, METHOD_NOT_ALLOWED,
                "Method " + e.getMethod() + " is not supported here");
    }

    /** Any other error is a bug: it is logged, and the client gets a generic message without internal details. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorDto> unexpected(Exception e) {
        log.error("Unexpected error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR, "Unexpected error");
    }

    private static ResponseEntity<ErrorDto> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ErrorDto(status.value(), code, message, Instant.now()));
    }
}

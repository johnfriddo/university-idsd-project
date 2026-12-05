package it.unict.isd.solar.api;

import it.unict.isd.solar.domain.InvalidPeriodException;
import it.unict.isd.solar.dto.ErrorDto;
import it.unict.isd.solar.security.AccessDeniedException;
import it.unict.isd.solar.security.AuthenticationException;
import it.unict.isd.solar.service.PeriodNotFoundException;
import java.time.Instant;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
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
    static final String UNAUTHORIZED = "UNAUTHORIZED";
    static final String FORBIDDEN = "FORBIDDEN";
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

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorDto> invalidBody(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(error -> "Field '" + error.getField() + "' " + error.getDefaultMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        return error(HttpStatus.BAD_REQUEST, VALIDATION_ERROR, message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorDto> unreadableBody(HttpMessageNotReadableException e) {
        return error(HttpStatus.BAD_REQUEST, VALIDATION_ERROR, "Missing or malformed JSON body");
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

    /** Wrong credentials, or a missing, expired or tampered token. */
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ErrorDto> unauthenticated(AuthenticationException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(new ErrorDto(HttpStatus.UNAUTHORIZED.value(), UNAUTHORIZED, e.getMessage(), Instant.now()));
    }

    /** A valid token whose role lacks the permission, as decided by the Reference Monitor. */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ErrorDto> forbidden(AccessDeniedException e) {
        return error(HttpStatus.FORBIDDEN, FORBIDDEN, e.getMessage());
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

    /**
     * Any other client error raised by Spring MVC (for instance an unsupported content type) keeps its status.
     * Anything else is a bug: it is logged, and the client gets a generic message without internal details.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorDto> unexpected(Exception e) {
        if (e instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
            HttpStatus status = HttpStatus.valueOf(response.getStatusCode().value());
            return error(status, status.name(), status.getReasonPhrase());
        }
        log.error("Unexpected error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR, "Unexpected error");
    }

    private static ResponseEntity<ErrorDto> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ErrorDto(status.value(), code, message, Instant.now()));
    }
}

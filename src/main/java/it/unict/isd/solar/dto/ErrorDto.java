package it.unict.isd.solar.dto;

import java.time.Instant;

/**
 * The body of every error response.
 *
 * @param status    HTTP status
 * @param code      machine-readable code, such as {@code NOT_FOUND}
 * @param message   explanation for the user
 * @param timestamp when the error happened
 */
public record ErrorDto(int status, String code, String message, Instant timestamp) {
}

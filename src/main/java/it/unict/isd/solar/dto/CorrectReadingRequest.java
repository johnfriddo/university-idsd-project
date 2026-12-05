package it.unict.isd.solar.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Correction of a reading (UC13): all the new values together.
 *
 * @param requestId unique id chosen by the client: sending the same request again does not apply it twice
 */
public record CorrectReadingRequest(@NotNull UUID requestId, @NotNull @Valid ReadingValuesDto values) {
}

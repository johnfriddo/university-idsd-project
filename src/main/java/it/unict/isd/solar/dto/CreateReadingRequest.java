package it.unict.isd.solar.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Insertion of a reading (UC12).
 *
 * @param requestId unique id chosen by the client: sending the same request again does not insert it twice
 */
public record CreateReadingRequest(@NotNull UUID requestId, @NotNull LocalDateTime time,
        @NotNull @Valid ReadingValuesDto values) {
}

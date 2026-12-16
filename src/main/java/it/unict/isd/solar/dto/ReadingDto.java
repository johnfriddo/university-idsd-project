package it.unict.isd.solar.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Data Transfer Object (slide L5) of one reading. The same record travels in both directions:
 * <ul>
 *   <li>from the server: a reading of a day, or one of its past states in the correction history, where
 *       {@code changedBy} and {@code changedAt} tell who replaced that state and when;</li>
 *   <li>to the server: the values of a new reading ({@code time} required) or of a correction ({@code time},
 *       {@code id} and the other fields are ignored).</li>
 * </ul>
 * The constraints only exclude what is physically impossible; they are wider than the ranges of the dataset.
 */
public record ReadingDto(
        Long id,
        LocalDateTime time,
        @PositiveOrZero int energyWh,
        @PositiveOrZero double ghi,
        @DecimalMin("-90") @DecimalMax("60") double temperature,
        boolean sun,
        @Min(1) @Max(5) int weatherType,
        Integer revision,
        String changedBy,
        Instant changedAt) {
}

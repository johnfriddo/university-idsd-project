package it.unict.isd.solar.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * All the quantities measured in one reading. It works as a bulk accessor: the values travel together in one
 * object instead of one call per value, and a correction sends them all at once.
 *
 * <p>The constraints apply to the values written by the administrator and only exclude what is physically
 * impossible; they are wider than the ranges found in the dataset.
 */
public record ReadingValuesDto(
        @PositiveOrZero int energyWh,
        @PositiveOrZero double ghi,
        @DecimalMin("-90") @DecimalMax("60") double temperature,
        @Min(800) @Max(1100) int pressure,
        @Min(0) @Max(100) int humidity,
        @PositiveOrZero double windSpeed,
        @PositiveOrZero double rain1h,
        @PositiveOrZero double snow1h,
        @Min(0) @Max(100) int cloudsAll,
        boolean isSun,
        @Min(0) @Max(1440) int sunlightMinutes,
        @Min(0) @Max(1440) int dayLengthMinutes,
        @DecimalMin("0") @DecimalMax("1") double sunlightRatio,
        @Min(1) @Max(5) int weatherType) {
}

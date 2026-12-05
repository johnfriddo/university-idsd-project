package it.unict.isd.solar.dto;

import java.time.LocalDateTime;

/**
 * One reading.
 *
 * @param id     identifier, used to correct the reading
 * @param time   start of the 15-minute interval
 * @param values the measured quantities
 */
public record ReadingDto(long id, LocalDateTime time, ReadingValuesDto values) {
}

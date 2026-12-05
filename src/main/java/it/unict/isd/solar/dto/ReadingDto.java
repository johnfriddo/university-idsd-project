package it.unict.isd.solar.dto;

import java.time.LocalDateTime;

/**
 * One reading.
 *
 * @param id       identifier, used to correct the reading
 * @param time     start of the 15-minute interval
 * @param values   the measured quantities
 * @param revision how many corrections are in force: 0 for a reading as imported or inserted
 */
public record ReadingDto(long id, LocalDateTime time, ReadingValuesDto values, int revision) {
}

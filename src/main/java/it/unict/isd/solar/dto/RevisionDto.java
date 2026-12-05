package it.unict.isd.solar.dto;

import java.time.Instant;

/**
 * A previous state of a reading, saved before a correction.
 *
 * @param revision       the revision the reading had in that state
 * @param changedAt      when the correction that replaced it was made
 * @param changedBy      who made it
 * @param previousValues the values before the correction
 */
public record RevisionDto(int revision, Instant changedAt, String changedBy, ReadingValuesDto previousValues) {
}

package it.unict.isd.solar.dto;

import java.time.LocalDateTime;

/**
 * One position of a ranking of hours.
 *
 * @param rank      1 for the highest value
 * @param hourStart start of the hour
 * @param value     energy in Wh, or mean GHI
 */
public record HourValueDto(int rank, LocalDateTime hourStart, double value) {
}

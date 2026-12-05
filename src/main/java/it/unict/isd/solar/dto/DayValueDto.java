package it.unict.isd.solar.dto;

import java.time.LocalDate;

/**
 * One position of a ranking of days.
 *
 * @param rank  1 for the highest value
 * @param date  the day
 * @param value energy in Wh, or radiation in Wh/m²
 */
public record DayValueDto(int rank, LocalDate date, double value) {
}

package it.unict.isd.solar.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * The periods with data, for the period menu of the client.
 *
 * @param firstDay first day of the dataset, or null if there is no data
 * @param lastDay  last day of the dataset, or null if there is no data
 * @param periods  the whole dataset, then the years, then the months
 */
public record PeriodsDto(LocalDate firstDay, LocalDate lastDay, List<PeriodDto> periods) {
}

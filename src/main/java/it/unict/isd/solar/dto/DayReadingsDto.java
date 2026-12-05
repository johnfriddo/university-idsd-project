package it.unict.isd.solar.dto;

import java.time.LocalDate;
import java.util.List;

/** The readings of one day, ordered by time (empty for a day without data). */
public record DayReadingsDto(LocalDate date, List<ReadingDto> readings) {
}

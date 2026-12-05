package it.unict.isd.solar.dto;

import java.time.LocalDate;

/**
 * A period the analyses can be consulted for.
 *
 * @param id   identifier used in the URLs: {@code all}, {@code 2019} or {@code 2019-06}
 * @param type {@code ALL}, {@code YEAR} or {@code MONTH}
 * @param from first day, included
 * @param to   last day, included
 */
public record PeriodDto(String id, String type, LocalDate from, LocalDate to) {
}

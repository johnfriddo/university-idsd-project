package it.unict.isd.solar.dto;

import java.time.LocalDate;

/**
 * Production and radiation of one day.
 *
 * @param date      the day
 * @param energyWh  energy produced, in Wh
 * @param radiation solar radiation received, in Wh/m² (sum of the hourly mean GHI)
 */
public record DailyEnergyDto(LocalDate date, long energyWh, double radiation) {
}

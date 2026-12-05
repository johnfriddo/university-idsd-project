package it.unict.isd.solar.dto;

import java.time.YearMonth;

/**
 * Production of one month.
 *
 * @param month                the month, as {@code 2019-06}
 * @param totalEnergyWh        energy produced in the month, in Wh
 * @param averageDailyEnergyWh total divided by the days with data
 * @param daysWithData         days of the month that have readings
 */
public record MonthlyProductionDto(YearMonth month, long totalEnergyWh, double averageDailyEnergyWh,
        int daysWithData) {
}

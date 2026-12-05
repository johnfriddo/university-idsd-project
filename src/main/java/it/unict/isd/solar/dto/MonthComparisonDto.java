package it.unict.isd.solar.dto;

import java.time.YearMonth;

/**
 * A month compared with the same month of the previous year.
 *
 * @param changePercent the change of the total in percent; null when the previous total is zero
 */
public record MonthComparisonDto(YearMonth month, long totalEnergyWh, YearMonth previousMonth,
        long previousTotalEnergyWh, Double changePercent) {
}

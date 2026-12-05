package it.unict.isd.solar.dto;

import java.util.List;

/**
 * Everything the production page of a period shows, in a single response.
 *
 * @param period               the period
 * @param totalEnergyWh        energy produced in the period, in Wh
 * @param averageDailyEnergyWh average production per day (days without data are left out)
 * @param daysWithData         days of the period that have readings
 * @param hourlyProfile        average production for each hour of the day
 * @param months               total and daily average of each month
 * @param days                 production of each day
 */
public record ProductionReportDto(
        PeriodDto period,
        long totalEnergyWh,
        double averageDailyEnergyWh,
        int daysWithData,
        List<HourlyAverageDto> hourlyProfile,
        List<MonthlyProductionDto> months,
        List<DailyEnergyDto> days) {
}

package it.unict.isd.solar.domain;

import java.time.LocalDate;
import java.util.Map;

/**
 * Every result computed for one period: the whole dataset ({@code all}), a year ({@code 2019}) or a month
 * ({@code 2019-06}). It is computed once by {@code AnalysisService} and stored as JSON, so a request only reads it.
 *
 * <p>The series are ordered maps from a label to a value: an hour of the day ({@code "10"}), a day
 * ({@code "2019-06-15"}), a month ({@code "2019-06"}), an hour of a day ({@code "2019-06-15T10:00"}) or a weather
 * condition ({@code "1"} to {@code "5"}). Energies are in Wh. Every average divides by the elements that have data,
 * so the days missing because of interruptions of the series are left out instead of counting as zero.
 *
 * @param period                the period identifier
 * @param firstDay              first day with data in the period
 * @param lastDay               last day with data in the period
 * @param totalWh               energy produced in the period
 * @param daysWithData          days with at least one reading
 * @param dailyAverageWh        average production of a day
 * @param hourlyAverageWh       average production of each hour of the day, 0 to 23
 * @param dailyWh               production of each day
 * @param monthlyTotalWh        total production of each month
 * @param monthlyDailyAverageWh average daily production of each month
 * @param topProductionDays     the days with the highest production, best first
 * @param topProductionHours    the hours with the highest production, best first
 * @param topRadiationDays      the days with the highest radiation (sum of the mean GHI of their hours)
 * @param topRadiationHours     the hours with the highest radiation (mean GHI of their readings)
 * @param weatherAverageWh      average production of a daytime reading for each weather condition
 * @param bestMonth             for a year or the whole dataset, the month with the highest production
 * @param bestMonthWh           its production
 * @param previousYearWh        for a month, the production of the same month of the previous year, if known
 */
public record Analysis(
        String period,
        LocalDate firstDay,
        LocalDate lastDay,
        long totalWh,
        int daysWithData,
        double dailyAverageWh,
        Map<String, Double> hourlyAverageWh,
        Map<String, Double> dailyWh,
        Map<String, Double> monthlyTotalWh,
        Map<String, Double> monthlyDailyAverageWh,
        Map<String, Double> topProductionDays,
        Map<String, Double> topProductionHours,
        Map<String, Double> topRadiationDays,
        Map<String, Double> topRadiationHours,
        Map<String, Double> weatherAverageWh,
        String bestMonth,
        Double bestMonthWh,
        Double previousYearWh) {
}

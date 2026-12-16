package it.unict.isd.solar.dto;

import java.time.LocalDate;
import java.util.Map;

/**
 * Data Transfer Object (slide L5) with all the aggregated analyses of a period, so the client gets them with one
 * call instead of one call per chart. The series are ordered maps from a label to a value in Wh, as described in
 * {@link it.unict.isd.solar.domain.Analysis}. The analysis by weather condition is not here: only the analyst may
 * read it, through its own call.
 */
public record ReportDto(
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
        String bestMonth,
        Double bestMonthWh,
        Double previousYearWh) {
}

package it.unict.isd.solar.facade;

import it.unict.isd.solar.domain.DailyProduction;
import it.unict.isd.solar.domain.HourlyAverage;
import it.unict.isd.solar.domain.MonthlyProduction;
import it.unict.isd.solar.domain.Period;
import it.unict.isd.solar.domain.PeriodSummary;
import it.unict.isd.solar.domain.PeriodType;
import it.unict.isd.solar.domain.RankingEntry;
import it.unict.isd.solar.domain.WeatherStatistics;
import it.unict.isd.solar.dto.DailyEnergyDto;
import it.unict.isd.solar.dto.DayValueDto;
import it.unict.isd.solar.dto.HourValueDto;
import it.unict.isd.solar.dto.HourlyAverageDto;
import it.unict.isd.solar.dto.MonthComparisonDto;
import it.unict.isd.solar.dto.MonthlyProductionDto;
import it.unict.isd.solar.dto.PeriodDto;
import it.unict.isd.solar.dto.PeriodsDto;
import it.unict.isd.solar.dto.ProductionReportDto;
import it.unict.isd.solar.dto.RankingsDto;
import it.unict.isd.solar.dto.WeatherReportDto;
import it.unict.isd.solar.dto.WeatherStatsDto;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Assembler (slide L5_RemoteFacadeDTO): converts the precomputed analyses into DTOs. It only copies values: every
 * number was computed by the services.
 */
@Component
public class AnalysisAssembler {

    public PeriodDto writePeriodDto(Period period) {
        return new PeriodDto(period.id(), period.type().name(), period.from(), period.to());
    }

    /** The periods in the given order; the dataset bounds are those of the whole-dataset period. */
    public PeriodsDto writePeriodsDto(List<PeriodSummary> summaries) {
        Period all = summaries.stream()
                .filter(summary -> summary.getPeriodType() == PeriodType.ALL)
                .map(PeriodSummary::getPeriod)
                .findFirst()
                .orElse(null);
        return new PeriodsDto(
                all == null ? null : all.from(),
                all == null ? null : all.to(),
                summaries.stream().map(summary -> writePeriodDto(summary.getPeriod())).toList());
    }

    public ProductionReportDto writeProductionReportDto(PeriodSummary summary, List<HourlyAverage> hourlyProfile,
            List<MonthlyProduction> months, List<DailyProduction> days) {
        return new ProductionReportDto(
                writePeriodDto(summary.getPeriod()),
                summary.getTotalEnergyWh(),
                summary.getAverageDailyEnergyWh(),
                summary.getDaysWithData(),
                hourlyProfile.stream()
                        .map(h -> new HourlyAverageDto(h.getHourOfDay(), h.getAverageEnergyWh(), h.getDaysWithData()))
                        .toList(),
                months.stream().map(this::writeMonthDto).toList(),
                days.stream()
                        .map(d -> new DailyEnergyDto(d.getDate(), d.getEnergyWh(), d.getRadiation()))
                        .toList());
    }

    public RankingsDto writeRankingsDto(Period period, List<RankingEntry> productionDays,
            List<RankingEntry> productionHours, List<RankingEntry> radiationDays, List<RankingEntry> radiationHours) {
        return new RankingsDto(
                writePeriodDto(period),
                days(productionDays),
                hours(productionHours),
                days(radiationDays),
                hours(radiationHours));
    }

    public WeatherReportDto writeWeatherReportDto(Period period, List<WeatherStatistics> statistics) {
        return new WeatherReportDto(
                writePeriodDto(period),
                statistics.stream().map(this::writeWeatherStatsDto).toList());
    }

    public MonthlyProductionDto writeMonthDto(MonthlyProduction month) {
        return new MonthlyProductionDto(month.getMonth(), month.getTotalEnergyWh(), month.getAverageDailyEnergyWh(),
                month.getDaysWithData());
    }

    public WeatherStatsDto writeWeatherStatsDto(WeatherStatistics statistics) {
        return new WeatherStatsDto(statistics.getWeatherType(), statistics.getCondition().name(),
                statistics.getReadings(), statistics.getAverageEnergyWh(), statistics.getAverageGhi());
    }

    /** A ranking of days as a list of positions. */
    public List<DayValueDto> writeDayValuesDto(List<RankingEntry> entries) {
        return days(entries);
    }

    /** A month and the same month of the previous year; the summary must hold the comparison. */
    public MonthComparisonDto writeMonthComparisonDto(PeriodSummary month) {
        return new MonthComparisonDto(
                month.getPeriod().yearMonth(),
                month.getTotalEnergyWh(),
                month.getPeriod().yearMonth().minusYears(1),
                month.getPreviousYearEnergyWh().orElseThrow(),
                month.getChangePercent().orElse(null));
    }

    private static List<DayValueDto> days(List<RankingEntry> entries) {
        return entries.stream().map(e -> new DayValueDto(e.getPosition(), e.getDate(), e.getValue())).toList();
    }

    private static List<HourValueDto> hours(List<RankingEntry> entries) {
        return entries.stream().map(e -> new HourValueDto(e.getPosition(), e.getStart(), e.getValue())).toList();
    }
}

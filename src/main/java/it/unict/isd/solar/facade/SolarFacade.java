package it.unict.isd.solar.facade;

import it.unict.isd.solar.domain.PeriodSummary;
import it.unict.isd.solar.domain.RankingKind;
import it.unict.isd.solar.dto.DayReadingsDto;
import it.unict.isd.solar.dto.DayValueDto;
import it.unict.isd.solar.dto.MonthComparisonDto;
import it.unict.isd.solar.dto.MonthlyProductionDto;
import it.unict.isd.solar.dto.PeriodsDto;
import it.unict.isd.solar.dto.ProductionReportDto;
import it.unict.isd.solar.dto.RankingsDto;
import it.unict.isd.solar.dto.WeatherReportDto;
import it.unict.isd.solar.dto.WeatherStatsDto;
import it.unict.isd.solar.security.Permission;
import it.unict.isd.solar.security.RequiresPermission;
import it.unict.isd.solar.service.AnalysisService;
import it.unict.isd.solar.service.ReadingService;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Remote Facade (slide L5_RemoteFacadeDTO): the coarse-grained entry point of the server towards the client.
 *
 * <ul>
 *   <li>Each method gives a page of the client everything it shows in one call, so the client makes one remote
 *       call instead of many fine-grained ones.</li>
 *   <li>It holds no domain logic: it asks the services for domain objects and has the Assemblers turn them
 *       into DTOs.</li>
 *   <li>Each method is one transaction (read-only here), as the slides suggest: the services it calls see the
 *       same state of the database, and no transaction stays open after returning to the client.</li>
 * </ul>
 *
 * <p>Every method declares with {@link RequiresPermission} the permission it requires: the Reference Monitor
 * checks it before the method runs, so the facade contains no security code.
 */
@Component
public class SolarFacade {

    private final AnalysisService analyses;
    private final ReadingService readings;
    private final AnalysisAssembler analysisAssembler;
    private final ReadingAssembler readingAssembler;

    public SolarFacade(AnalysisService analyses, ReadingService readings, AnalysisAssembler analysisAssembler,
            ReadingAssembler readingAssembler) {
        this.analyses = analyses;
        this.readings = readings;
        this.analysisAssembler = analysisAssembler;
        this.readingAssembler = readingAssembler;
    }

    /** UC2: the periods with data, for the period menu. */
    @RequiresPermission(Permission.READ_AGGREGATES)
    @Transactional(readOnly = true)
    public PeriodsDto getPeriods() {
        return analysisAssembler.writePeriodsDto(analyses.periods());
    }

    /** UC5, UC6: totals, averages per hour of the day, per day and per month of a period. */
    @RequiresPermission(Permission.READ_AGGREGATES)
    @Transactional(readOnly = true)
    public ProductionReportDto getProductionReport(String periodId) {
        PeriodSummary summary = analyses.summary(periodId);
        return analysisAssembler.writeProductionReportDto(summary, analyses.hourlyProfile(periodId),
                analyses.monthlyProduction(periodId), analyses.dailyProduction(periodId));
    }

    /** UC3, UC4: days and hours with the highest production and radiation in a period. */
    @RequiresPermission(Permission.READ_AGGREGATES)
    @Transactional(readOnly = true)
    public RankingsDto getRankings(String periodId, int limit) {
        PeriodSummary summary = analyses.summary(periodId);
        return analysisAssembler.writeRankingsDto(summary.getPeriod(),
                analyses.ranking(periodId, RankingKind.PRODUCTION_DAY, limit),
                analyses.ranking(periodId, RankingKind.PRODUCTION_HOUR, limit),
                analyses.ranking(periodId, RankingKind.RADIATION_DAY, limit),
                analyses.ranking(periodId, RankingKind.RADIATION_HOUR, limit));
    }

    /** UC8: average production for each weather condition in a period. */
    @RequiresPermission(Permission.READ_WEATHER_ANALYSIS)
    @Transactional(readOnly = true)
    public WeatherReportDto getWeatherReport(String periodId) {
        PeriodSummary summary = analyses.summary(periodId);
        return analysisAssembler.writeWeatherReportDto(summary.getPeriod(), analyses.weatherStatistics(periodId));
    }

    /** UC9: the single readings of a day. */
    @RequiresPermission(Permission.READ_READINGS)
    @Transactional(readOnly = true)
    public DayReadingsDto getDayReadings(LocalDate day) {
        return readingAssembler.writeDayDto(day, readings.readingsOf(day));
    }

    // ---------------------------------------------------------------- suggestions (UC7), called by the batch

    /** The days with the highest production in a period. */
    @RequiresPermission(Permission.READ_AGGREGATES)
    @Transactional(readOnly = true)
    public List<DayValueDto> bestDays(String periodId, int limit) {
        return analysisAssembler.writeDayValuesDto(analyses.ranking(periodId, RankingKind.PRODUCTION_DAY, limit));
    }

    /** The most productive month of the whole dataset or of a year. */
    @RequiresPermission(Permission.READ_AGGREGATES)
    @Transactional(readOnly = true)
    public MonthlyProductionDto bestMonth(String periodId) {
        return analysisAssembler.writeMonthDto(analyses.bestMonth(periodId));
    }

    /** A month compared with the same month of the previous year. */
    @RequiresPermission(Permission.READ_AGGREGATES)
    @Transactional(readOnly = true)
    public MonthComparisonDto monthVsPreviousYear(YearMonth month) {
        return analysisAssembler.writeMonthComparisonDto(analyses.monthComparison(month));
    }

    /** The weather condition with the highest average production in a period: a weather analysis. */
    @RequiresPermission(Permission.READ_WEATHER_ANALYSIS)
    @Transactional(readOnly = true)
    public WeatherStatsDto bestWeather(String periodId) {
        return analysisAssembler.writeWeatherStatsDto(analyses.bestWeather(periodId));
    }
}

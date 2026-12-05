package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.DailyProduction;
import it.unict.isd.solar.domain.HourlyAverage;
import it.unict.isd.solar.domain.MonthlyProduction;
import it.unict.isd.solar.domain.Period;
import it.unict.isd.solar.domain.PeriodSummary;
import it.unict.isd.solar.domain.RankingEntry;
import it.unict.isd.solar.domain.RankingKind;
import it.unict.isd.solar.domain.ReadingFigures;
import it.unict.isd.solar.domain.WeatherStatistics;
import it.unict.isd.solar.repository.DailyProductionRepository;
import it.unict.isd.solar.repository.HourlyAverageRepository;
import it.unict.isd.solar.repository.MonthlyProductionRepository;
import it.unict.isd.solar.repository.PeriodSummaryRepository;
import it.unict.isd.solar.repository.RankingEntryRepository;
import it.unict.isd.solar.repository.ReadingRepository;
import it.unict.isd.solar.repository.WeatherStatisticsRepository;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes the analyses once and serves them from the database.
 *
 * <p>{@link #computeAll()} runs after the import and stores every result of every period. Afterwards a request
 * only reads stored results: nothing is computed while serving it. When the readings of a day change,
 * {@link #recomputePeriodsOf(LocalDate)} recomputes only the results that depend on that day.
 */
@Service
public class AnalysisService {

    private final ReadingRepository readings;
    private final DailyProductionRepository dailyProduction;
    private final MonthlyProductionRepository monthlyProduction;
    private final PeriodSummaryRepository summaries;
    private final HourlyAverageRepository hourlyAverages;
    private final RankingEntryRepository rankings;
    private final WeatherStatisticsRepository weatherStatistics;
    private final AnalysisCalculator calculator = new AnalysisCalculator();

    public AnalysisService(ReadingRepository readings, DailyProductionRepository dailyProduction,
            MonthlyProductionRepository monthlyProduction, PeriodSummaryRepository summaries,
            HourlyAverageRepository hourlyAverages, RankingEntryRepository rankings,
            WeatherStatisticsRepository weatherStatistics) {
        this.readings = readings;
        this.dailyProduction = dailyProduction;
        this.monthlyProduction = monthlyProduction;
        this.summaries = summaries;
        this.hourlyAverages = hourlyAverages;
        this.rankings = rankings;
        this.weatherStatistics = weatherStatistics;
    }

    // ---------------------------------------------------------------- computation

    /** Replaces every stored result with results computed from the current readings. */
    @Transactional
    public void computeAll() {
        deleteAllResults();
        List<ReadingFigures> figures = readings.findAllFigures();
        if (figures.isEmpty()) {
            return;
        }
        List<DailyProduction> days = calculator.dailyProduction(figures);
        List<MonthlyProduction> months = calculator.monthlyProduction(days);
        dailyProduction.saveAll(days);
        monthlyProduction.saveAll(months);
        Map<YearMonth, MonthlyProduction> monthIndex = AnalysisCalculator.byMonth(months);
        for (Period period : Period.covering(firstDay(figures), lastDay(figures))) {
            List<ReadingFigures> ofPeriod = AnalysisCalculator.within(period, figures);
            if (!ofPeriod.isEmpty()) {
                save(calculator.analyze(period, ofPeriod, monthIndex));
            }
        }
    }

    /**
     * Recomputes the results that depend on the readings of {@code day}: the day, its month, and the periods
     * listed by {@link Period#affectedBy}. Periods that gain their first readings are created; periods left
     * without readings are removed.
     */
    @Transactional
    public void recomputePeriodsOf(LocalDate day) {
        List<ReadingFigures> figures = readings.findAllFigures();
        if (figures.isEmpty()) {
            deleteAllResults();
            return;
        }
        YearMonth month = YearMonth.from(day);
        dailyProduction.deleteAllByIdInBatch(List.of(day));
        dailyProduction.saveAll(calculator.dailyProduction(AnalysisCalculator.on(day, figures)));
        monthlyProduction.deleteAllByIdInBatch(List.of(month.toString()));
        monthlyProduction.saveAll(calculator.monthlyProduction(
                calculator.dailyProduction(AnalysisCalculator.within(Period.month(month), figures))));

        Map<YearMonth, MonthlyProduction> monthIndex = AnalysisCalculator.byMonth(monthlyProduction.findAll());
        for (Period period : Period.affectedBy(day, firstDay(figures), lastDay(figures))) {
            deleteResults(period.id());
            List<ReadingFigures> ofPeriod = AnalysisCalculator.within(period, figures);
            if (!ofPeriod.isEmpty()) {
                save(calculator.analyze(period, ofPeriod, monthIndex));
            }
        }
    }

    /** Whether results have been computed. */
    @Transactional(readOnly = true)
    public boolean hasResults() {
        return summaries.count() > 0;
    }

    private void save(PeriodAnalysis analysis) {
        summaries.save(analysis.summary());
        hourlyAverages.saveAll(analysis.hourlyProfile());
        rankings.saveAll(analysis.rankings());
        weatherStatistics.saveAll(analysis.weather());
    }

    private void deleteResults(String periodId) {
        summaries.deleteByPeriodId(periodId);
        hourlyAverages.deleteByPeriodId(periodId);
        rankings.deleteByPeriodId(periodId);
        weatherStatistics.deleteByPeriodId(periodId);
    }

    private void deleteAllResults() {
        summaries.deleteAllInBatch();
        hourlyAverages.deleteAllInBatch();
        rankings.deleteAllInBatch();
        weatherStatistics.deleteAllInBatch();
        dailyProduction.deleteAllInBatch();
        monthlyProduction.deleteAllInBatch();
    }

    private static LocalDate firstDay(List<ReadingFigures> figures) {
        return figures.getFirst().date();
    }

    private static LocalDate lastDay(List<ReadingFigures> figures) {
        return figures.getLast().date();
    }

    // ---------------------------------------------------------------- queries (read stored results only)

    /** The periods with data: the whole dataset first, then the years, then the months, in time order. */
    @Transactional(readOnly = true)
    public List<PeriodSummary> periods() {
        return summaries.findAll().stream()
                .sorted(Comparator.comparing(PeriodSummary::getPeriodType)
                        .thenComparing(summary -> summary.getPeriod().from()))
                .toList();
    }

    /**
     * Totals, daily average, best month (for a year or the whole dataset) and comparison with the previous
     * year (for a month).
     *
     * @throws it.unict.isd.solar.domain.InvalidPeriodException if the identifier is malformed
     * @throws PeriodNotFoundException                         if the period has no data
     */
    @Transactional(readOnly = true)
    public PeriodSummary summary(String periodId) {
        Period.requireValidId(periodId);
        return summaries.findById(periodId).orElseThrow(() -> new PeriodNotFoundException(periodId));
    }

    /** Average production of each hour of the day that has data in the period. */
    @Transactional(readOnly = true)
    public List<HourlyAverage> hourlyProfile(String periodId) {
        summary(periodId);
        return hourlyAverages.findByPeriodIdOrderByHourOfDay(periodId);
    }

    /** Production of each day with data in the period. */
    @Transactional(readOnly = true)
    public List<DailyProduction> dailyProduction(String periodId) {
        Period period = summary(periodId).getPeriod();
        return dailyProduction.findByProductionDateBetweenOrderByProductionDate(period.from(), period.to());
    }

    /** Total and daily average of each month with data in the period. */
    @Transactional(readOnly = true)
    public List<MonthlyProduction> monthlyProduction(String periodId) {
        Period period = summary(periodId).getPeriod();
        return monthlyProduction.findByFirstDayBetweenOrderByFirstDay(period.from(), period.to());
    }

    /**
     * The first {@code limit} positions of a ranking of the period.
     *
     * @throws InvalidRequestException if {@code limit} is not between 1 and {@link AnalysisCalculator#RANKING_SIZE}
     */
    @Transactional(readOnly = true)
    public List<RankingEntry> ranking(String periodId, RankingKind kind, int limit) {
        if (limit < 1 || limit > AnalysisCalculator.RANKING_SIZE) {
            throw new InvalidRequestException(
                    "The limit must be between 1 and " + AnalysisCalculator.RANKING_SIZE + ": " + limit);
        }
        summary(periodId);
        return rankings.findByPeriodIdAndKindAndPositionLessThanEqualOrderByPosition(periodId, kind, limit);
    }

    /** Averages of the daytime readings of the period, for each weather condition. */
    @Transactional(readOnly = true)
    public List<WeatherStatistics> weatherStatistics(String periodId) {
        summary(periodId);
        return weatherStatistics.findByPeriodIdOrderByWeatherType(periodId);
    }

    // ---------------------------------------------------------------- suggestions (stored results only)

    /**
     * The month with the highest production of the whole dataset or of a year, chosen when the analyses were
     * computed.
     *
     * @throws InvalidRequestException if the period is a single month
     */
    @Transactional(readOnly = true)
    public MonthlyProduction bestMonth(String periodId) {
        YearMonth best = summary(periodId).getBestMonth().orElseThrow(() -> new InvalidRequestException(
                "The best month is defined for the whole dataset or a year, not for " + periodId));
        return monthlyProduction.findById(best.toString()).orElseThrow();
    }

    /**
     * The summary of a month, which holds the comparison with the same month of the previous year.
     *
     * @throws PeriodNotFoundException if the month, or the same month of the previous year, has no data
     */
    @Transactional(readOnly = true)
    public PeriodSummary monthComparison(YearMonth month) {
        PeriodSummary summary = summary(month.toString());
        if (summary.getPreviousYearEnergyWh().isEmpty()) {
            throw new PeriodNotFoundException(month.minusYears(1).toString());
        }
        return summary;
    }

    /**
     * The weather condition with the highest average production of the daytime readings in the period; on a tie,
     * the one with the lowest code.
     *
     * @throws PeriodNotFoundException if the period has no data
     */
    @Transactional(readOnly = true)
    public WeatherStatistics bestWeather(String periodId) {
        return weatherStatistics(periodId).stream()
                .max(Comparator.comparingDouble(WeatherStatistics::getAverageEnergyWh)
                        .thenComparing(WeatherStatistics::getWeatherType, Comparator.reverseOrder()))
                .orElseThrow(() -> new PeriodNotFoundException(periodId));
    }
}

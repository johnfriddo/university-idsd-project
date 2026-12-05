package it.unict.isd.solar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;
import static org.assertj.core.api.Assertions.tuple;

import it.unict.isd.solar.domain.DailyProduction;
import it.unict.isd.solar.domain.HourlyAverage;
import it.unict.isd.solar.domain.MonthlyProduction;
import it.unict.isd.solar.domain.Period;
import it.unict.isd.solar.domain.PeriodSummary;
import it.unict.isd.solar.domain.RankingEntry;
import it.unict.isd.solar.domain.RankingKind;
import it.unict.isd.solar.domain.ReadingFigures;
import it.unict.isd.solar.domain.WeatherStatistics;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

/**
 * Checks every analysis against values computed by hand on the readings of the test sample
 * ({@code readings-sample.csv}): 1, 2 and 4 June 2017, with 3 June missing.
 *
 * <pre>
 * day         hour  energy (Wh)                 mean GHI of the hour
 * 2017-06-01  02    0 + 0 + 0 + 0 = 0            (0 + 0 + 0 + 1.6) / 4 = 0.4
 *             10    3317+3310+3533+3807 = 13967  774.0 / 4 = 193.5
 * 2017-06-02  10    4043+4129+3998+4251 = 16421  843.3 / 4 = 210.825
 *             11    4048+4198+4126+4006 = 16378  858.5 / 4 = 214.625
 * 2017-06-04  10    957+941+901+888 = 3687       203.6 / 4 = 50.9
 * </pre>
 */
class AnalysisCalculatorTest {

    private static final Offset<Double> PRECISION = offset(1e-9);

    private final AnalysisCalculator calculator = new AnalysisCalculator();

    private final Period june = Period.month(YearMonth.of(2017, 6));

    @Test
    void computesTheProductionAndRadiationOfEachDay() {
        List<DailyProduction> days = calculator.dailyProduction(sample());

        assertThat(days).extracting(DailyProduction::getDate, DailyProduction::getEnergyWh,
                DailyProduction::getReadings).containsExactly(
                        tuple(LocalDate.of(2017, 6, 1), 13967L, 8),
                        tuple(LocalDate.of(2017, 6, 2), 32799L, 8),
                        tuple(LocalDate.of(2017, 6, 4), 3687L, 4));
        assertThat(days.get(0).getRadiation()).isCloseTo(0.4 + 193.5, PRECISION);
        assertThat(days.get(1).getRadiation()).isCloseTo(210.825 + 214.625, PRECISION);
        assertThat(days.get(2).getRadiation()).isCloseTo(50.9, PRECISION);
    }

    @Test
    void computesTheProductionOfEachMonthWithoutCountingMissingDays() {
        List<MonthlyProduction> months = calculator.monthlyProduction(calculator.dailyProduction(sample()));

        assertThat(months).hasSize(1);
        MonthlyProduction month = months.getFirst();
        assertThat(month.getMonth()).isEqualTo(YearMonth.of(2017, 6));
        assertThat(month.getTotalEnergyWh()).isEqualTo(50453);
        assertThat(month.getDaysWithData()).isEqualTo(3);
        assertThat(month.getAverageDailyEnergyWh()).isCloseTo(50453 / 3.0, PRECISION);
    }

    @Test
    void summarisesThePeriodWithTheDailyAverageOverTheDaysWithData() {
        PeriodSummary summary = analyze(june).summary();

        assertThat(summary.getTotalEnergyWh()).isEqualTo(50453);
        assertThat(summary.getDaysWithData()).isEqualTo(3);
        assertThat(summary.getAverageDailyEnergyWh()).isCloseTo(16817.666666666668, PRECISION);
    }

    @Test
    void averagesEachHourOfTheDayOverTheDaysThatHaveIt() {
        List<HourlyAverage> profile = analyze(june).hourlyProfile();

        assertThat(profile).extracting(HourlyAverage::getHourOfDay, HourlyAverage::getDaysWithData)
                .containsExactly(tuple(2, 1), tuple(10, 3), tuple(11, 1));
        assertThat(profile.get(0).getAverageEnergyWh()).isZero();
        assertThat(profile.get(1).getAverageEnergyWh()).isCloseTo((13967 + 16421 + 3687) / 3.0, PRECISION);
        assertThat(profile.get(2).getAverageEnergyWh()).isCloseTo(16378, PRECISION);
    }

    @Test
    void ranksDaysAndHoursByProduction() {
        List<RankingEntry> rankings = analyze(june).rankings();

        assertThat(ranking(rankings, RankingKind.PRODUCTION_DAY))
                .extracting(RankingEntry::getPosition, RankingEntry::getStart, RankingEntry::getValue)
                .containsExactly(
                        tuple(1, at(2, 0), 32799.0),
                        tuple(2, at(1, 0), 13967.0),
                        tuple(3, at(4, 0), 3687.0));
        assertThat(ranking(rankings, RankingKind.PRODUCTION_HOUR))
                .extracting(RankingEntry::getStart, RankingEntry::getValue)
                .containsExactly(
                        tuple(at(2, 10), 16421.0),
                        tuple(at(2, 11), 16378.0),
                        tuple(at(1, 10), 13967.0),
                        tuple(at(4, 10), 3687.0),
                        tuple(at(1, 2), 0.0));
    }

    @Test
    void ranksDaysAndHoursByRadiation() {
        List<RankingEntry> rankings = analyze(june).rankings();

        assertThat(ranking(rankings, RankingKind.RADIATION_DAY)).extracting(RankingEntry::getStart)
                .containsExactly(at(2, 0), at(1, 0), at(4, 0));
        assertThat(ranking(rankings, RankingKind.RADIATION_DAY).getFirst().getValue())
                .isCloseTo(425.45, PRECISION);
        assertThat(ranking(rankings, RankingKind.RADIATION_HOUR))
                .extracting(RankingEntry::getStart)
                .containsExactly(at(2, 11), at(2, 10), at(1, 10), at(4, 10), at(1, 2));
        assertThat(ranking(rankings, RankingKind.RADIATION_HOUR).getFirst().getValue())
                .isCloseTo(214.625, PRECISION);
    }

    @Test
    void breaksTiesInFavourOfTheEarlierDay() {
        List<ReadingFigures> twoEqualDays = List.of(
                figure(at(5, 10), 500, 10.0, true, 1),
                figure(at(3, 10), 500, 10.0, true, 1));

        List<RankingEntry> rankings = calculator.analyze(june, twoEqualDays, Map.of()).rankings();

        assertThat(ranking(rankings, RankingKind.PRODUCTION_DAY)).extracting(RankingEntry::getStart)
                .containsExactly(at(3, 0), at(5, 0));
    }

    @Test
    void keepsTheFirstFiftyPositionsOfEachRanking() {
        List<ReadingFigures> sixtyHours = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            sixtyHours.add(figure(LocalDateTime.of(2017, 6, 1, 0, 0).plusHours(i), i, i, true, 1));
        }

        List<RankingEntry> hours = ranking(calculator.analyze(june, sixtyHours, Map.of()).rankings(),
                RankingKind.PRODUCTION_HOUR);

        assertThat(hours).hasSize(AnalysisCalculator.RANKING_SIZE);
        assertThat(hours.getFirst().getValue()).isEqualTo(59.0);
        assertThat(hours.getLast().getValue()).isEqualTo(10.0);
    }

    @Test
    void averagesEachWeatherConditionOverDaytimeReadingsOnly() {
        List<WeatherStatistics> weather = analyze(june).weather();

        // the readings at 02:00 and 02:15 of 1 June are at night and do not count
        assertThat(weather).extracting(WeatherStatistics::getWeatherType, WeatherStatistics::getReadings)
                .containsExactly(tuple(2, 6L), tuple(3, 8L), tuple(5, 4L));
        assertThat(weather.get(0).getAverageEnergyWh()).isCloseTo(16378 / 6.0, PRECISION);
        assertThat(weather.get(0).getAverageGhi()).isCloseTo((1.6 + 858.5) / 6, PRECISION);
        assertThat(weather.get(1).getAverageEnergyWh()).isCloseTo((13967 + 16421) / 8.0, PRECISION);
        assertThat(weather.get(2).getAverageEnergyWh()).isCloseTo(3687 / 4.0, PRECISION);
        assertThat(weather.get(2).getAverageGhi()).isCloseTo(50.9, PRECISION);
    }

    @Test
    void findsTheBestMonthOfAYear() {
        Map<YearMonth, MonthlyProduction> months = AnalysisCalculator.byMonth(List.of(
                new MonthlyProduction(YearMonth.of(2017, 5), 40000, 31),
                new MonthlyProduction(YearMonth.of(2017, 6), 50453, 3),
                new MonthlyProduction(YearMonth.of(2018, 6), 90000, 30)));

        PeriodSummary year = calculator.analyze(Period.year(2017), sample(), months).summary();

        // June 2018 has a higher total but is outside 2017
        assertThat(year.getBestMonth()).contains(YearMonth.of(2017, 6));
        assertThat(year.getBestMonthEnergyWh()).contains(50453L);
        assertThat(year.getPreviousYearEnergyWh()).isEmpty();
    }

    @Test
    void comparesAMonthWithTheSameMonthOfThePreviousYear() {
        Map<YearMonth, MonthlyProduction> months = AnalysisCalculator.byMonth(List.of(
                new MonthlyProduction(YearMonth.of(2016, 6), 40000, 30),
                new MonthlyProduction(YearMonth.of(2017, 6), 50453, 3)));

        PeriodSummary summary = calculator.analyze(june, sample(), months).summary();

        assertThat(summary.getPreviousYearEnergyWh()).contains(40000L);
        assertThat(summary.getChangePercent().orElseThrow()).isCloseTo((50453 - 40000) * 100.0 / 40000, PRECISION);
        assertThat(summary.getBestMonth()).isEmpty();
    }

    @Test
    void hasNoComparisonWithoutThePreviousYear() {
        PeriodSummary summary = analyze(june).summary();

        assertThat(summary.getPreviousYearEnergyWh()).isEmpty();
        assertThat(summary.getChangePercent()).isEmpty();
    }

    private PeriodAnalysis analyze(Period period) {
        List<ReadingFigures> sample = sample();
        Map<YearMonth, MonthlyProduction> months =
                AnalysisCalculator.byMonth(calculator.monthlyProduction(calculator.dailyProduction(sample)));
        return calculator.analyze(period, sample, months);
    }

    private static List<RankingEntry> ranking(List<RankingEntry> entries, RankingKind kind) {
        return entries.stream().filter(entry -> entry.getKind() == kind).toList();
    }

    private static LocalDateTime at(int juneDay, int hour) {
        return LocalDateTime.of(2017, 6, juneDay, hour, 0);
    }

    private static ReadingFigures figure(LocalDateTime time, int energyWh, double ghi, boolean isSun,
            int weatherType) {
        return new ReadingFigures(time, energyWh, ghi, isSun, weatherType);
    }

    /** The 20 readings of readings-sample.csv (time, energy, GHI, isSun, weather type). */
    static List<ReadingFigures> sample() {
        return List.of(
                figure(at(1, 2), 0, 0.0, false, 2),
                figure(at(1, 2).plusMinutes(15), 0, 0.0, false, 2),
                figure(at(1, 2).plusMinutes(30), 0, 0.0, true, 2),
                figure(at(1, 2).plusMinutes(45), 0, 1.6, true, 2),
                figure(at(1, 10), 3317, 197.7, true, 3),
                figure(at(1, 10).plusMinutes(15), 3310, 176.3, true, 3),
                figure(at(1, 10).plusMinutes(30), 3533, 203.0, true, 3),
                figure(at(1, 10).plusMinutes(45), 3807, 197.0, true, 3),
                figure(at(2, 10), 4043, 203.9, true, 3),
                figure(at(2, 10).plusMinutes(15), 4129, 207.8, true, 3),
                figure(at(2, 10).plusMinutes(30), 3998, 217.8, true, 3),
                figure(at(2, 10).plusMinutes(45), 4251, 213.8, true, 3),
                figure(at(2, 11), 4048, 207.5, true, 2),
                figure(at(2, 11).plusMinutes(15), 4198, 215.8, true, 2),
                figure(at(2, 11).plusMinutes(30), 4126, 218.8, true, 2),
                figure(at(2, 11).plusMinutes(45), 4006, 216.4, true, 2),
                figure(at(4, 10), 957, 48.3, true, 5),
                figure(at(4, 10).plusMinutes(15), 941, 53.0, true, 5),
                figure(at(4, 10).plusMinutes(30), 901, 50.9, true, 5),
                figure(at(4, 10).plusMinutes(45), 888, 51.4, true, 5));
    }
}

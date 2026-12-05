package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.DailyProduction;
import it.unict.isd.solar.domain.HourlyAverage;
import it.unict.isd.solar.domain.MonthlyProduction;
import it.unict.isd.solar.domain.Period;
import it.unict.isd.solar.domain.PeriodSummary;
import it.unict.isd.solar.domain.PeriodType;
import it.unict.isd.solar.domain.RankingEntry;
import it.unict.isd.solar.domain.RankingKind;
import it.unict.isd.solar.domain.ReadingFigures;
import it.unict.isd.solar.domain.WeatherStatistics;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

/**
 * Computes the analyses from the readings. It holds no state and does not touch the database, so every result
 * can be checked against values computed by hand.
 *
 * <p>Definitions:
 * <ul>
 *   <li>the production of an hour is the sum of the energy of its readings; its radiation is the mean GHI of its
 *       readings;</li>
 *   <li>the production of a day is the sum of the energy of its readings; its radiation is the sum of the
 *       radiation of its hours;</li>
 *   <li>every average divides a sum by the number of elements that have data, so the days and hours missing
 *       because of interruptions of the series are left out instead of counting as zero.</li>
 * </ul>
 */
public final class AnalysisCalculator {

    /** Positions stored for every ranking. */
    public static final int RANKING_SIZE = 50;

    /** Totals of one hour with data. */
    private record HourTotal(LocalDateTime start, long energyWh, double meanGhi) {
    }

    /** The production of each day that has readings, ordered by date. */
    public List<DailyProduction> dailyProduction(List<ReadingFigures> figures) {
        List<DailyProduction> days = new ArrayList<>();
        groupBy(figures, ReadingFigures::date).forEach((date, readings) -> {
            long energy = readings.stream().mapToLong(ReadingFigures::energyWh).sum();
            double radiation = hourTotals(readings).stream().mapToDouble(HourTotal::meanGhi).sum();
            days.add(new DailyProduction(date, energy, radiation, readings.size()));
        });
        return days;
    }

    /** The production of each month that has days with data, ordered by month. */
    public List<MonthlyProduction> monthlyProduction(List<DailyProduction> days) {
        List<MonthlyProduction> months = new ArrayList<>();
        groupBy(days, day -> YearMonth.from(day.getDate())).forEach((month, daysOfMonth) -> months.add(
                new MonthlyProduction(month, daysOfMonth.stream().mapToLong(DailyProduction::getEnergyWh).sum(),
                        daysOfMonth.size())));
        return months;
    }

    /**
     * Computes every result of a period.
     *
     * @param period  the period
     * @param figures the readings of the period
     * @param months  the production of every month of the dataset, used for the best month of a year or of
     *                the whole dataset, and for the comparison of a month with the same month of the previous
     *                year
     */
    public PeriodAnalysis analyze(Period period, List<ReadingFigures> figures,
            Map<YearMonth, MonthlyProduction> months) {
        List<DailyProduction> days = dailyProduction(figures);
        List<HourTotal> hours = hourTotals(figures);
        return new PeriodAnalysis(
                summary(period, days, months),
                hourlyProfile(period, hours),
                rankings(period, days, hours),
                weather(period, figures));
    }

    private PeriodSummary summary(Period period, List<DailyProduction> days,
            Map<YearMonth, MonthlyProduction> months) {
        long total = days.stream().mapToLong(DailyProduction::getEnergyWh).sum();
        PeriodSummary summary = new PeriodSummary(period, total, days.size());
        if (period.type() == PeriodType.MONTH) {
            MonthlyProduction previous = months.get(period.yearMonth().minusYears(1));
            if (previous != null) {
                summary.setPreviousYear(previous.getTotalEnergyWh());
            }
        } else {
            months.values().stream()
                    .filter(month -> period.contains(month.getMonth().atDay(1)))
                    // highest total; on a tie, the earliest month
                    .max(Comparator.comparingLong(MonthlyProduction::getTotalEnergyWh)
                            .thenComparing(MonthlyProduction::getMonth, Comparator.reverseOrder()))
                    .ifPresent(best -> summary.setBestMonth(best.getMonth(), best.getTotalEnergyWh()));
        }
        return summary;
    }

    private List<HourlyAverage> hourlyProfile(Period period, List<HourTotal> hours) {
        List<HourlyAverage> profile = new ArrayList<>();
        groupBy(hours, hour -> hour.start().getHour()).forEach((hourOfDay, sameHour) -> profile.add(
                new HourlyAverage(period.id(), hourOfDay,
                        sameHour.stream().mapToLong(HourTotal::energyWh).average().orElseThrow(),
                        sameHour.size())));
        return profile;
    }

    private List<RankingEntry> rankings(Period period, List<DailyProduction> days, List<HourTotal> hours) {
        List<RankingEntry> entries = new ArrayList<>();
        entries.addAll(rank(period, RankingKind.PRODUCTION_DAY, days,
                day -> day.getDate().atStartOfDay(), DailyProduction::getEnergyWh));
        entries.addAll(rank(period, RankingKind.PRODUCTION_HOUR, hours, HourTotal::start, HourTotal::energyWh));
        entries.addAll(rank(period, RankingKind.RADIATION_DAY, days,
                day -> day.getDate().atStartOfDay(), DailyProduction::getRadiation));
        entries.addAll(rank(period, RankingKind.RADIATION_HOUR, hours, HourTotal::start, HourTotal::meanGhi));
        return entries;
    }

    /** The first {@link #RANKING_SIZE} items by decreasing value; on a tie, the earliest comes first. */
    private static <T> List<RankingEntry> rank(Period period, RankingKind kind, List<T> items,
            Function<T, LocalDateTime> start, ToDoubleFunction<T> value) {
        List<T> best = items.stream()
                .sorted(Comparator.comparingDouble(value).reversed().thenComparing(start))
                .limit(RANKING_SIZE)
                .toList();
        List<RankingEntry> entries = new ArrayList<>(best.size());
        for (int i = 0; i < best.size(); i++) {
            T item = best.get(i);
            entries.add(new RankingEntry(period.id(), kind, i + 1, start.apply(item), value.applyAsDouble(item)));
        }
        return entries;
    }

    private List<WeatherStatistics> weather(Period period, List<ReadingFigures> figures) {
        List<WeatherStatistics> statistics = new ArrayList<>();
        List<ReadingFigures> daytime = figures.stream().filter(ReadingFigures::isSun).toList();
        groupBy(daytime, ReadingFigures::weatherType).forEach((type, readings) -> statistics.add(
                new WeatherStatistics(period.id(), type, readings.size(),
                        readings.stream().mapToInt(ReadingFigures::energyWh).average().orElseThrow(),
                        readings.stream().mapToDouble(ReadingFigures::ghi).average().orElseThrow())));
        return statistics;
    }

    private static List<HourTotal> hourTotals(List<ReadingFigures> figures) {
        List<HourTotal> hours = new ArrayList<>();
        groupBy(figures, ReadingFigures::hourStart).forEach((start, readings) -> hours.add(new HourTotal(start,
                readings.stream().mapToLong(ReadingFigures::energyWh).sum(),
                readings.stream().mapToDouble(ReadingFigures::ghi).average().orElseThrow())));
        return hours;
    }

    /** Groups items by key, with the keys in ascending order and the items in their original order. */
    private static <T, K extends Comparable<? super K>> Map<K, List<T>> groupBy(List<T> items,
            Function<T, K> key) {
        return items.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.toList()));
    }

    /** Index of months by their {@link YearMonth}. */
    public static Map<YearMonth, MonthlyProduction> byMonth(List<MonthlyProduction> months) {
        return months.stream().collect(Collectors.toMap(MonthlyProduction::getMonth, month -> month,
                (first, second) -> first, TreeMap::new));
    }

    /** The readings of {@code figures} that fall in {@code period}. */
    public static List<ReadingFigures> within(Period period, List<ReadingFigures> figures) {
        return figures.stream().filter(figure -> period.contains(figure.date())).toList();
    }

    /** The readings of {@code figures} of one day. */
    public static List<ReadingFigures> on(LocalDate day, List<ReadingFigures> figures) {
        return figures.stream().filter(figure -> figure.date().equals(day)).toList();
    }
}

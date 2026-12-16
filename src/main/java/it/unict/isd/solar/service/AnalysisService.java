package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.Analysis;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.repository.SolarRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Computes the analyses once, stores them, and serves them.
 *
 * <p>The periods are the whole dataset ({@code all}), each year ({@code 2019}) and each month ({@code 2019-06}).
 * {@link #computeAll()} runs after the import and stores an {@link Analysis} for every period with data; afterwards
 * a request only reads a stored result. When the readings of a day change, {@link #recomputePeriodsOf(LocalDate)}
 * recomputes only the periods that depend on that day.
 *
 * <p>Definitions: the production of an hour or of a day is the sum of the energy of its readings; the radiation of
 * an hour is the mean GHI of its readings, that of a day the sum of the radiation of its hours. Every average divides
 * by the elements with data, so the days missing because of interruptions of the series are not counted as zero.
 */
@Service
public class AnalysisService {

    public static final String ALL = "all";
    /** Positions kept in every ranking. */
    public static final int RANKING_SIZE = 10;

    private static final Pattern PERIOD = Pattern.compile("all|\\d{4}|\\d{4}-(0[1-9]|1[0-2])");

    private final SolarRepository repository;

    public AnalysisService(SolarRepository repository) {
        this.repository = repository;
    }

    // ---------------------------------------------------------------- computation

    /** Replaces every stored analysis with one computed from the current readings. */
    public void computeAll() {
        repository.deleteAllAnalyses();
        List<Reading> readings = repository.findAllReadings();
        if (readings.isEmpty()) {
            return;
        }
        Map<YearMonth, Long> months = monthlyTotals(readings);
        for (String period : periodsCovering(readings.getFirst().getDate(), readings.getLast().getDate())) {
            computeAndSave(period, readings, months);
        }
    }

    /**
     * Recomputes the periods whose results change when the readings of {@code day} change: its month, its year, the
     * whole dataset, and the same month of the following year, whose comparison with the previous year uses the
     * total of the month of {@code day}.
     */
    public void recomputePeriodsOf(LocalDate day) {
        List<Reading> readings = repository.findAllReadings();
        Map<YearMonth, Long> months = monthlyTotals(readings);
        YearMonth month = YearMonth.from(day);
        for (String period : List.of(month.toString(), month.plusYears(1).toString(),
                Integer.toString(day.getYear()), ALL)) {
            computeAndSave(period, readings, months);
        }
    }

    private void computeAndSave(String period, List<Reading> readings, Map<YearMonth, Long> months) {
        List<Reading> ofPeriod = readings.stream().filter(reading -> contains(period, reading.getDate())).toList();
        if (ofPeriod.isEmpty()) {
            repository.deleteAnalysis(period);
        } else {
            repository.saveAnalysis(analyze(period, ofPeriod, months));
        }
    }

    /**
     * Computes every result of a period.
     *
     * @param readings the readings of the period, ordered by time
     * @param months   the total of every month of the dataset, for the comparison with the previous year
     */
    static Analysis analyze(String period, List<Reading> readings, Map<YearMonth, Long> months) {
        Map<LocalDate, List<Reading>> byDay = groupBy(readings, Reading::getDate);
        Map<LocalDateTime, List<Reading>> byHour = groupBy(readings,
                reading -> reading.getTime().truncatedTo(ChronoUnit.HOURS));

        Map<LocalDateTime, Double> hourEnergy = new TreeMap<>();
        Map<LocalDateTime, Double> hourRadiation = new TreeMap<>();
        byHour.forEach((hour, ofHour) -> {
            hourEnergy.put(hour, (double) energy(ofHour));
            hourRadiation.put(hour, ofHour.stream().mapToDouble(Reading::getGhi).average().orElseThrow());
        });
        Map<LocalDate, Double> dayEnergy = new TreeMap<>();
        Map<LocalDate, Double> dayRadiation = new TreeMap<>();
        byDay.forEach((day, ofDay) -> dayEnergy.put(day, (double) energy(ofDay)));
        hourRadiation.forEach((hour, radiation) -> dayRadiation.merge(hour.toLocalDate(), radiation, Double::sum));

        Map<String, Double> hourlyAverage = new LinkedHashMap<>();
        groupBy(List.copyOf(hourEnergy.keySet()), LocalDateTime::getHour).forEach((hourOfDay, hours) ->
                hourlyAverage.put(hourOfDay.toString(),
                        hours.stream().mapToDouble(hourEnergy::get).average().orElseThrow()));

        Map<String, Double> monthlyTotal = new LinkedHashMap<>();
        Map<String, Double> monthlyDailyAverage = new LinkedHashMap<>();
        groupBy(List.copyOf(dayEnergy.keySet()), YearMonth::from).forEach((month, days) -> {
            double total = days.stream().mapToDouble(dayEnergy::get).sum();
            monthlyTotal.put(month.toString(), total);
            monthlyDailyAverage.put(month.toString(), total / days.size());
        });

        Map<String, Double> weather = new LinkedHashMap<>();
        groupBy(readings.stream().filter(Reading::isSun).toList(), Reading::getWeatherType).forEach((type, ofType) ->
                weather.put(type.toString(), ofType.stream().mapToInt(Reading::getEnergyWh).average().orElseThrow()));

        long total = energy(readings);
        String bestMonth = null;
        Double bestMonthWh = null;
        Double previousYearWh = null;
        if (period.length() == 7) {
            Long previous = months.get(YearMonth.parse(period).minusYears(1));
            previousYearWh = previous == null ? null : previous.doubleValue();
        } else {
            Map.Entry<String, Double> best = top(monthlyTotal, 1).entrySet().iterator().next();
            bestMonth = best.getKey();
            bestMonthWh = best.getValue();
        }
        return new Analysis(period, readings.getFirst().getDate(), readings.getLast().getDate(), total,
                byDay.size(), (double) total / byDay.size(), hourlyAverage, labelled(dayEnergy, LocalDate::toString),
                monthlyTotal, monthlyDailyAverage,
                top(labelled(dayEnergy, LocalDate::toString), RANKING_SIZE),
                top(labelled(hourEnergy, LocalDateTime::toString), RANKING_SIZE),
                top(labelled(dayRadiation, LocalDate::toString), RANKING_SIZE),
                top(labelled(hourRadiation, LocalDateTime::toString), RANKING_SIZE),
                weather, bestMonth, bestMonthWh, previousYearWh);
    }

    private static Map<YearMonth, Long> monthlyTotals(List<Reading> readings) {
        return readings.stream().collect(Collectors.groupingBy(reading -> YearMonth.from(reading.getTime()),
                TreeMap::new, Collectors.summingLong(Reading::getEnergyWh)));
    }

    private static long energy(List<Reading> readings) {
        return readings.stream().mapToLong(Reading::getEnergyWh).sum();
    }

    /** The {@code size} entries with the highest value, best first; on a tie, the earliest label comes first. */
    private static Map<String, Double> top(Map<String, Double> values, int size) {
        Map<String, Double> best = new LinkedHashMap<>();
        values.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(size)
                .forEach(entry -> best.put(entry.getKey(), entry.getValue()));
        return best;
    }

    private static <K> Map<String, Double> labelled(Map<K, Double> values, Function<K, String> label) {
        Map<String, Double> result = new LinkedHashMap<>();
        values.forEach((key, value) -> result.put(label.apply(key), value));
        return result;
    }

    /** Groups items by key, with the keys in ascending order and the items in their original order. */
    private static <T, K extends Comparable<? super K>> Map<K, List<T>> groupBy(List<T> items, Function<T, K> key) {
        return items.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.toList()));
    }

    /** The whole dataset, then every year, then every month between two days. */
    private static List<String> periodsCovering(LocalDate first, LocalDate last) {
        List<String> periods = new ArrayList<>();
        periods.add(ALL);
        for (int year = first.getYear(); year <= last.getYear(); year++) {
            periods.add(Integer.toString(year));
        }
        for (YearMonth month = YearMonth.from(first); !month.isAfter(YearMonth.from(last)); month = month.plusMonths(1)) {
            periods.add(month.toString());
        }
        return periods;
    }

    private static boolean contains(String period, LocalDate day) {
        return period.equals(ALL) || day.toString().startsWith(period);
    }

    // ---------------------------------------------------------------- queries (stored results only)

    /** The periods with data: the whole dataset first, then the years, then the months. */
    public List<String> periods() {
        return repository.findPeriods();
    }

    /**
     * The stored analysis of a period.
     *
     * @throws ResponseStatusException 400 if the identifier is malformed, 404 if the period has no data
     */
    public Analysis analysis(String period) {
        if (period == null || !PERIOD.matcher(period).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A period is 'all', a year like 2019 or a month like 2019-06: " + period);
        }
        return repository.findAnalysis(period).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "No data for period " + period));
    }

    // ---------------------------------------------------------------- suggestions (stored results only)

    /** The {@code limit} days with the highest production of a period. */
    public Map<String, Double> bestDays(String period, int limit) {
        if (limit < 1 || limit > RANKING_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The limit must be between 1 and " + RANKING_SIZE + ": " + limit);
        }
        return top(analysis(period).topProductionDays(), limit);
    }

    /** The month with the highest production of the whole dataset or of a year. */
    public Map<String, Double> bestMonth(String period) {
        Analysis analysis = analysis(period);
        if (analysis.bestMonth() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The best month is defined for the whole dataset or a year, not for " + period);
        }
        return Map.of(analysis.bestMonth(), analysis.bestMonthWh());
    }

    /** The production of a month and of the same month of the previous year, in this order. */
    public Map<String, Double> monthComparison(String month) {
        if (month == null || month.length() != 7) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A month is written like 2019-06: " + month);
        }
        Analysis analysis = analysis(month);
        String previous = YearMonth.parse(month).minusYears(1).toString();
        if (analysis.previousYearWh() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No data for period " + previous);
        }
        Map<String, Double> comparison = new LinkedHashMap<>();
        comparison.put(month, (double) analysis.totalWh());
        comparison.put(previous, analysis.previousYearWh());
        return comparison;
    }

    /** The weather condition with the highest average production of a daytime reading in a period. */
    public Map<String, Double> bestWeather(String period) {
        Map<String, Double> weather = analysis(period).weatherAverageWh();
        if (weather.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No daytime readings in period " + period);
        }
        return top(weather, 1);
    }
}

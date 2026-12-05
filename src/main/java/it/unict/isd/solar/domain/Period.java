package it.unict.isd.solar.domain;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A period the analyses are computed for: the whole dataset, a calendar year or a calendar month.
 *
 * <p>The identifier is what the client uses: {@code all}, {@code 2019} or {@code 2019-06}.
 *
 * @param id   the identifier
 * @param type the kind of period
 * @param from the first day, included
 * @param to   the last day, included
 */
public record Period(String id, PeriodType type, LocalDate from, LocalDate to) {

    public static final String ALL_ID = "all";

    private static final Pattern VALID_ID = Pattern.compile("all|\\d{4}|\\d{4}-(0[1-9]|1[0-2])");

    public Period {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("Period " + id + " ends before it starts");
        }
    }

    /** The whole dataset, from its first to its last day. */
    public static Period all(LocalDate firstDay, LocalDate lastDay) {
        return new Period(ALL_ID, PeriodType.ALL, firstDay, lastDay);
    }

    public static Period year(int year) {
        return new Period(Integer.toString(year), PeriodType.YEAR,
                LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
    }

    public static Period month(YearMonth month) {
        return new Period(month.toString(), PeriodType.MONTH, month.atDay(1), month.atEndOfMonth());
    }

    /**
     * Every period that can hold data between two days: the whole dataset, each year and each month.
     */
    public static List<Period> covering(LocalDate firstDay, LocalDate lastDay) {
        List<Period> periods = new ArrayList<>();
        periods.add(all(firstDay, lastDay));
        for (int year = firstDay.getYear(); year <= lastDay.getYear(); year++) {
            periods.add(year(year));
        }
        for (YearMonth month = YearMonth.from(firstDay); !month.isAfter(YearMonth.from(lastDay));
                month = month.plusMonths(1)) {
            periods.add(month(month));
        }
        return periods;
    }

    /**
     * The periods whose stored results change when the readings of {@code day} change: its month, its year,
     * the whole dataset, and the same month of the following year, whose comparison with the previous year
     * uses the total of the month of {@code day}.
     */
    public static List<Period> affectedBy(LocalDate day, LocalDate firstDay, LocalDate lastDay) {
        YearMonth month = YearMonth.from(day);
        return List.of(month(month), month(month.plusYears(1)), year(day.getYear()), all(firstDay, lastDay));
    }

    /**
     * @throws InvalidPeriodException if {@code id} is not {@code all}, a year or a month
     */
    public static void requireValidId(String id) {
        if (id == null || !VALID_ID.matcher(id).matches()) {
            throw new InvalidPeriodException(id);
        }
    }

    public boolean contains(LocalDate day) {
        return !day.isBefore(from) && !day.isAfter(to);
    }

    /** For a month period, the month; otherwise an exception. */
    public YearMonth yearMonth() {
        if (type != PeriodType.MONTH) {
            throw new IllegalStateException("Period " + id + " is not a month");
        }
        return YearMonth.from(from);
    }
}

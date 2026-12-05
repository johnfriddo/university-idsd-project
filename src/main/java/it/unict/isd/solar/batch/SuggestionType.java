package it.unict.isd.solar.batch;

/** The kinds of suggestion a batch can ask for. */
public enum SuggestionType {

    /** The days with the highest production. Parameters: {@code period}, optional {@code limit} (1–50, default 10). */
    BEST_DAYS,

    /** The most productive month. Parameter: {@code period}, the whole dataset ({@code all}) or a year. */
    BEST_MONTH,

    /** A month against the same month of the previous year. Parameter: {@code month}, e.g. {@code 2019-06}. */
    MONTH_VS_PREVIOUS_YEAR,

    /** The weather condition with the highest average production; analysts only. Parameter: {@code period}. */
    BEST_WEATHER
}

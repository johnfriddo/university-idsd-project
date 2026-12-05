package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.HourlyAverage;
import it.unict.isd.solar.domain.PeriodSummary;
import it.unict.isd.solar.domain.RankingEntry;
import it.unict.isd.solar.domain.WeatherStatistics;
import java.util.List;

/** All the results computed for one period, ready to be stored. */
public record PeriodAnalysis(
        PeriodSummary summary,
        List<HourlyAverage> hourlyProfile,
        List<RankingEntry> rankings,
        List<WeatherStatistics> weather) {
}

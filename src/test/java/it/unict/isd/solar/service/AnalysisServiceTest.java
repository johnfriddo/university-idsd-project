package it.unict.isd.solar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.offset;

import it.unict.isd.solar.TestData;
import it.unict.isd.solar.domain.Analysis;
import it.unict.isd.solar.domain.Reading;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.server.ResponseStatusException;

/** Every analysis checked against the values computed by hand on the sample (see {@link TestData}). */
@SpringBootTest
class AnalysisServiceTest {

    private static final Offset<Double> PRECISION = offset(1e-9);

    @Autowired
    private AnalysisService analyses;

    @Autowired
    private ReadingService readings;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void loadSample() {
        TestData.reset(jdbc, readings, analyses);
    }

    @Test
    void storesOneAnalysisForTheDatasetEachYearAndEachMonth() {
        assertThat(analyses.periods()).containsExactly("all", "2017", "2017-06");
    }

    @Test
    void computesTotalsAndTheDailyAverageOverTheDaysWithData() {
        Analysis june = analyses.analysis("2017-06");

        assertThat(june.firstDay()).isEqualTo(LocalDate.of(2017, 6, 1));
        assertThat(june.lastDay()).isEqualTo(LocalDate.of(2017, 6, 4));
        assertThat(june.totalWh()).isEqualTo(50453);
        assertThat(june.daysWithData()).isEqualTo(3);
        assertThat(june.dailyAverageWh()).isCloseTo(50453 / 3.0, PRECISION);
        assertThat(june.dailyWh()).containsExactly(entry("2017-06-01", 13967.0), entry("2017-06-02", 32799.0),
                entry("2017-06-04", 3687.0));
    }

    @Test
    void averagesEachHourOfTheDayOverTheDaysThatHaveIt() {
        Analysis june = analyses.analysis("2017-06");

        assertThat(june.hourlyAverageWh()).containsOnlyKeys("2", "10", "11");
        assertThat(june.hourlyAverageWh().get("2")).isZero();
        assertThat(june.hourlyAverageWh().get("10")).isCloseTo((13967 + 16421 + 3687) / 3.0, PRECISION);
        assertThat(june.hourlyAverageWh().get("11")).isEqualTo(16378.0);
    }

    @Test
    void computesTheMonthlyTotalAndAverage() {
        Analysis year = analyses.analysis("2017");

        assertThat(year.monthlyTotalWh()).containsExactly(entry("2017-06", 50453.0));
        assertThat(year.monthlyDailyAverageWh().get("2017-06")).isCloseTo(50453 / 3.0, PRECISION);
        assertThat(year.bestMonth()).isEqualTo("2017-06");
        assertThat(year.bestMonthWh()).isEqualTo(50453.0);
        assertThat(year.previousYearWh()).isNull();
    }

    @Test
    void ranksDaysAndHoursByProductionAndByRadiation() {
        Analysis june = analyses.analysis("2017-06");

        assertThat(june.topProductionDays().keySet()).containsExactly("2017-06-02", "2017-06-01", "2017-06-04");
        assertThat(june.topProductionHours().keySet()).containsExactly("2017-06-02T10:00", "2017-06-02T11:00",
                "2017-06-01T10:00", "2017-06-04T10:00", "2017-06-01T02:00");
        assertThat(june.topRadiationHours().keySet()).containsExactly("2017-06-02T11:00", "2017-06-02T10:00",
                "2017-06-01T10:00", "2017-06-04T10:00", "2017-06-01T02:00");
        assertThat(june.topRadiationHours().get("2017-06-01T02:00")).isCloseTo(0.4, PRECISION);
        assertThat(june.topRadiationDays().keySet()).containsExactly("2017-06-02", "2017-06-01", "2017-06-04");
        assertThat(june.topRadiationDays().get("2017-06-02")).isCloseTo(210.825 + 214.625, PRECISION);
        assertThat(june.topRadiationDays().get("2017-06-01")).isCloseTo(0.4 + 193.5, PRECISION);
    }

    @Test
    void averagesTheDaytimeReadingsOfEachWeatherCondition() {
        // weather 2: the two readings of 02:30 and 02:45 (sun up, 0 Wh) and the four of 2 June 11:00
        assertThat(analyses.analysis("2017-06").weatherAverageWh()).containsOnlyKeys("2", "3", "5");
        assertThat(analyses.analysis("2017-06").weatherAverageWh().get("2")).isCloseTo(16378 / 6.0, PRECISION);
        assertThat(analyses.analysis("2017-06").weatherAverageWh().get("3")).isCloseTo(30388 / 8.0, PRECISION);
        assertThat(analyses.analysis("2017-06").weatherAverageWh().get("5")).isCloseTo(3687 / 4.0, PRECISION);
    }

    @Test
    void rejectsMalformedPeriodsAndPeriodsWithoutData() {
        assertThatThrownBy(() -> analyses.analysis("2017-13"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(400));
        assertThatThrownBy(() -> analyses.analysis("2018"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(404));
    }

    @Test
    void answersTheSuggestionsFromTheStoredResults() {
        assertThat(analyses.bestDays("all", 2)).containsExactly(entry("2017-06-02", 32799.0),
                entry("2017-06-01", 13967.0));
        assertThat(analyses.bestMonth("all")).containsExactly(entry("2017-06", 50453.0));
        assertThat(analyses.bestWeather("2017-06")).containsExactly(entry("3", 30388 / 8.0));
        assertThatThrownBy(() -> analyses.bestDays("all", 11)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> analyses.bestMonth("2017-06")).hasMessageContaining("whole dataset or a year");
        assertThatThrownBy(() -> analyses.monthComparison("2017-06")).hasMessageContaining("2016-06");
    }

    @Test
    void aNewReadingUpdatesItsPeriodsAndTheComparisonOfTheFollowingYear() {
        readings.create("admin", "request-1",
                new Reading(null, LocalDateTime.of(2016, 6, 10, 12, 0), 1000, 100, 20, true, 1, 0));

        assertThat(analyses.periods()).containsExactly("all", "2016", "2017", "2016-06", "2017-06");
        assertThat(analyses.analysis("all").totalWh()).isEqualTo(51453);
        assertThat(analyses.monthComparison("2017-06")).containsExactly(entry("2017-06", 50453.0),
                entry("2016-06", 1000.0));
    }
}

package it.unict.isd.solar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.offset;
import static org.assertj.core.api.Assertions.tuple;

import it.unict.isd.solar.domain.DailyProduction;
import it.unict.isd.solar.domain.HourlyAverage;
import it.unict.isd.solar.domain.InvalidPeriodException;
import it.unict.isd.solar.domain.Measurements;
import it.unict.isd.solar.domain.MonthlyProduction;
import it.unict.isd.solar.domain.PeriodSummary;
import it.unict.isd.solar.domain.PeriodType;
import it.unict.isd.solar.domain.RankingEntry;
import it.unict.isd.solar.domain.RankingKind;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.domain.WeatherCondition;
import it.unict.isd.solar.domain.WeatherStatistics;
import it.unict.isd.solar.importer.CsvImporter;
import it.unict.isd.solar.repository.ReadingRepository;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Computes the analyses of the test sample (1, 2 and 4 June 2017) in the in-memory database and reads them back.
 * The values are those checked by hand in {@link AnalysisCalculatorTest}.
 */
@SpringBootTest
class AnalysisServiceTest {

    private static final Path SAMPLE = Path.of("src/test/resources/readings-sample.csv");

    @Autowired
    private AnalysisService analyses;

    @Autowired
    private CsvImporter importer;

    @Autowired
    private ReadingRepository readings;

    @BeforeEach
    void importSampleAndComputeAnalyses() {
        readings.deleteAllInBatch();
        importer.importIfEmpty(SAMPLE);
        analyses.computeAll();
    }

    @Test
    void listsThePeriodsWithData() {
        assertThat(analyses.periods())
                .extracting(PeriodSummary::getPeriodId, PeriodSummary::getPeriodType)
                .containsExactly(
                        tuple("all", PeriodType.ALL),
                        tuple("2017", PeriodType.YEAR),
                        tuple("2017-06", PeriodType.MONTH));
        assertThat(analyses.summary("all").getPeriod().from()).isEqualTo(LocalDate.of(2017, 6, 1));
        assertThat(analyses.summary("all").getPeriod().to()).isEqualTo(LocalDate.of(2017, 6, 4));
    }

    @Test
    void storesTheSummaryOfEachPeriod() {
        for (String periodId : new String[] {"all", "2017", "2017-06"}) {
            PeriodSummary summary = analyses.summary(periodId);
            assertThat(summary.getTotalEnergyWh()).isEqualTo(50453);
            assertThat(summary.getDaysWithData()).isEqualTo(3);
            assertThat(summary.getAverageDailyEnergyWh()).isCloseTo(50453 / 3.0, offset(1e-9));
        }
        assertThat(analyses.summary("2017").getBestMonth()).contains(YearMonth.of(2017, 6));
        assertThat(analyses.summary("all").getBestMonthEnergyWh()).contains(50453L);
        assertThat(analyses.summary("2017-06").getPreviousYearEnergyWh()).isEmpty();
    }

    @Test
    void servesTheProductionOfEachDayAndMonth() {
        assertThat(analyses.dailyProduction("2017-06"))
                .extracting(DailyProduction::getDate, DailyProduction::getEnergyWh)
                .containsExactly(
                        tuple(LocalDate.of(2017, 6, 1), 13967L),
                        tuple(LocalDate.of(2017, 6, 2), 32799L),
                        tuple(LocalDate.of(2017, 6, 4), 3687L));
        assertThat(analyses.monthlyProduction("2017"))
                .extracting(MonthlyProduction::getMonth, MonthlyProduction::getTotalEnergyWh)
                .containsExactly(tuple(YearMonth.of(2017, 6), 50453L));
    }

    @Test
    void servesTheHourlyProfile() {
        assertThat(analyses.hourlyProfile("all"))
                .extracting(HourlyAverage::getHourOfDay, HourlyAverage::getDaysWithData)
                .containsExactly(tuple(2, 1), tuple(10, 3), tuple(11, 1));
    }

    @Test
    void servesTheFirstPositionsOfARanking() {
        assertThat(analyses.ranking("all", RankingKind.PRODUCTION_DAY, 2))
                .extracting(RankingEntry::getPosition, RankingEntry::getDate, RankingEntry::getValue)
                .containsExactly(
                        tuple(1, LocalDate.of(2017, 6, 2), 32799.0),
                        tuple(2, LocalDate.of(2017, 6, 1), 13967.0));
        assertThat(analyses.ranking("all", RankingKind.RADIATION_HOUR, 50)).hasSize(5);
    }

    @Test
    void servesTheWeatherStatistics() {
        assertThat(analyses.weatherStatistics("2017-06"))
                .extracting(WeatherStatistics::getCondition, WeatherStatistics::getReadings)
                .containsExactly(
                        tuple(WeatherCondition.PARTLY_CLOUDY, 6L),
                        tuple(WeatherCondition.CLOUDY, 8L),
                        tuple(WeatherCondition.PRECIPITATION, 4L));
    }

    @Test
    void rejectsMalformedAndUnknownPeriods() {
        assertThatThrownBy(() -> analyses.summary("2017-6")).isInstanceOf(InvalidPeriodException.class);
        assertThatThrownBy(() -> analyses.hourlyProfile("2015")).isInstanceOf(PeriodNotFoundException.class);
        assertThatThrownBy(() -> analyses.ranking("2017-07", RankingKind.PRODUCTION_DAY, 10))
                .isInstanceOf(PeriodNotFoundException.class);
    }

    @Test
    void rejectsALimitOutsideTheStoredPositions() {
        assertThatThrownBy(() -> analyses.ranking("all", RankingKind.PRODUCTION_DAY, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> analyses.ranking("all", RankingKind.PRODUCTION_DAY, 51))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void recomputesThePeriodsOfADayWhoseReadingsChanged() {
        // a reading is added on 3 June, the day missing from the sample
        readings.save(reading(LocalDateTime.of(2017, 6, 3, 12, 0), 1000, 1));

        analyses.recomputePeriodsOf(LocalDate.of(2017, 6, 3));

        PeriodSummary all = analyses.summary("all");
        assertThat(all.getTotalEnergyWh()).isEqualTo(51453);
        assertThat(all.getDaysWithData()).isEqualTo(4);
        assertThat(all.getAverageDailyEnergyWh()).isCloseTo(51453 / 4.0, offset(1e-9));
        assertThat(analyses.summary("2017-06").getTotalEnergyWh()).isEqualTo(51453);
        assertThat(analyses.dailyProduction("2017-06")).extracting(DailyProduction::getDate)
                .contains(LocalDate.of(2017, 6, 3));
        assertThat(analyses.hourlyProfile("2017").getLast().getHourOfDay()).isEqualTo(12);
        assertThat(analyses.weatherStatistics("all").getFirst().getCondition()).isEqualTo(WeatherCondition.CLEAR);
    }

    @Test
    void createsThePeriodsOfANewYearAndComparesWithThePreviousOne() {
        readings.save(reading(LocalDateTime.of(2018, 6, 1, 10, 0), 25000, 1));

        analyses.recomputePeriodsOf(LocalDate.of(2018, 6, 1));

        assertThat(analyses.periods()).extracting(PeriodSummary::getPeriodId)
                .containsExactly("all", "2017", "2018", "2017-06", "2018-06");
        assertThat(analyses.summary("all").getPeriod().to()).isEqualTo(LocalDate.of(2018, 6, 1));
        assertThat(analyses.summary("all").getBestMonth()).contains(YearMonth.of(2017, 6));
        PeriodSummary june2018 = analyses.summary("2018-06");
        assertThat(june2018.getPreviousYearEnergyWh()).contains(50453L);
        assertThat(june2018.getChangePercent().orElseThrow())
                .isCloseTo((25000 - 50453) * 100.0 / 50453, offset(1e-9));
    }

    @Test
    void updatesTheComparisonOfTheFollowingYearWhenAMonthChanges() {
        readings.save(reading(LocalDateTime.of(2018, 6, 1, 10, 0), 25000, 1));
        analyses.computeAll();

        // a change in June 2017 changes the comparison stored for June 2018
        readings.save(reading(LocalDateTime.of(2017, 6, 3, 12, 0), 1000, 1));
        analyses.recomputePeriodsOf(LocalDate.of(2017, 6, 3));

        assertThat(analyses.summary("2018-06").getPreviousYearEnergyWh()).contains(51453L);
    }

    @Test
    void computesNothingWhenThereAreNoReadings() {
        readings.deleteAllInBatch();

        analyses.computeAll();

        assertThat(analyses.hasResults()).isFalse();
        assertThat(analyses.periods()).isEmpty();
    }

    private static Reading reading(LocalDateTime time, int energyWh, int weatherType) {
        return new Reading(time, new Measurements(energyWh, 100.0, 20.0, 1015, 60, 2.0, 0.0, 0.0, 5, true,
                300, 1000, 0.3, weatherType));
    }
}

package it.unict.isd.solar.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class PeriodTest {

    @Test
    void buildsYearsAndMonthsWithTheirCalendarBounds() {
        assertThat(Period.year(2020)).isEqualTo(new Period("2020", PeriodType.YEAR,
                LocalDate.of(2020, 1, 1), LocalDate.of(2020, 12, 31)));
        assertThat(Period.month(YearMonth.of(2020, 2))).isEqualTo(new Period("2020-02", PeriodType.MONTH,
                LocalDate.of(2020, 2, 1), LocalDate.of(2020, 2, 29)));
    }

    @Test
    void coversTheWholeDatasetEachYearAndEachMonth() {
        assertThat(Period.covering(LocalDate.of(2017, 11, 15), LocalDate.of(2018, 2, 3)))
                .extracting(Period::id)
                .containsExactly("all", "2017", "2018", "2017-11", "2017-12", "2018-01", "2018-02");
    }

    @Test
    void theRealDatasetHasSeventyFivePeriods() {
        // 1 (all) + 6 years (2017-2022) + 68 months (January 2017 - August 2022)
        assertThat(Period.covering(LocalDate.of(2017, 1, 1), LocalDate.of(2022, 8, 31))).hasSize(75);
    }

    @Test
    void containsItsFirstAndLastDay() {
        Period june = Period.month(YearMonth.of(2019, 6));

        assertThat(june.contains(LocalDate.of(2019, 6, 1))).isTrue();
        assertThat(june.contains(LocalDate.of(2019, 6, 30))).isTrue();
        assertThat(june.contains(LocalDate.of(2019, 5, 31))).isFalse();
        assertThat(june.contains(LocalDate.of(2019, 7, 1))).isFalse();
    }

    @Test
    void aDayAffectsItsMonthTheSameMonthNextYearItsYearAndTheWholeDataset() {
        assertThat(Period.affectedBy(LocalDate.of(2019, 6, 15), LocalDate.of(2017, 1, 1), LocalDate.of(2022, 8, 31)))
                .extracting(Period::id)
                .containsExactly("2019-06", "2020-06", "2019", "all");
    }

    @Test
    void acceptsOnlyWellFormedIdentifiers() {
        assertThatCode(() -> Period.requireValidId("all")).doesNotThrowAnyException();
        assertThatCode(() -> Period.requireValidId("2019")).doesNotThrowAnyException();
        assertThatCode(() -> Period.requireValidId("2019-06")).doesNotThrowAnyException();

        for (String invalid : new String[] {"ALL", "19", "2019-6", "2019-13", "2019-00", "2019/06", "", null}) {
            assertThatThrownBy(() -> Period.requireValidId(invalid))
                    .as("'%s'", invalid)
                    .isInstanceOf(InvalidPeriodException.class);
        }
    }

    @Test
    void onlyMonthsHaveAYearMonth() {
        assertThat(Period.month(YearMonth.of(2019, 6)).yearMonth()).isEqualTo(YearMonth.of(2019, 6));
        assertThatThrownBy(() -> Period.year(2019).yearMonth()).isInstanceOf(IllegalStateException.class);
    }
}

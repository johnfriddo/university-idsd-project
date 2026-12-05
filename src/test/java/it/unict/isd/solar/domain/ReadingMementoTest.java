package it.unict.isd.solar.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** The Memento pattern on a reading: save the state, change it, go back. */
class ReadingMementoTest {

    private static final Measurements ORIGINAL =
            new Measurements(957, 48.3, 16.6, 1007, 89, 2.0, 0.92, 0.0, 100, true, 465, 1005, 0.46, 5);
    private static final Measurements CORRECTED =
            new Measurements(1957, 48.3, 16.6, 1007, 89, 2.0, 0.92, 0.0, 100, true, 465, 1005, 0.46, 5);
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    @Test
    void aNewReadingHasRevisionZero() {
        assertThat(reading().getRevision()).isZero();
    }

    @Test
    void theMementoKeepsTheStateBeforeTheCorrection() {
        Reading reading = reading();

        ReadingMemento memento = reading.createMemento("admin", NOW);
        reading.correct(CORRECTED);

        assertThat(reading.getMeasurements()).isEqualTo(CORRECTED);
        assertThat(reading.getRevision()).isEqualTo(1);
        assertThat(memento.getRevision()).isZero();
        assertThat(memento.getChangedBy()).isEqualTo("admin");
        assertThat(memento.getChangedAt()).isEqualTo(NOW);
        assertThat(reading.measurementsSavedIn(memento)).isEqualTo(ORIGINAL);
    }

    @Test
    void settingTheMementoBringsBackMeasurementsAndRevision() {
        Reading reading = reading();
        ReadingMemento beforeFirst = reading.createMemento("admin", NOW);
        reading.correct(CORRECTED);
        ReadingMemento beforeSecond = reading.createMemento("admin", NOW.plusSeconds(60));
        reading.correct(ORIGINAL);

        reading.setMemento(beforeSecond);
        assertThat(reading.getMeasurements()).isEqualTo(CORRECTED);
        assertThat(reading.getRevision()).isEqualTo(1);

        reading.setMemento(beforeFirst);
        assertThat(reading.getMeasurements()).isEqualTo(ORIGINAL);
        assertThat(reading.getRevision()).isZero();
    }

    @Test
    void refusesTheMementoOfAnotherReading() {
        ReadingMemento ofAnother = new ReadingMemento(42L, 0, ORIGINAL, "admin", NOW);

        assertThatThrownBy(() -> reading().setMemento(ofAnother)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> reading().measurementsSavedIn(ofAnother))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Reading reading() {
        return new Reading(LocalDateTime.of(2017, 6, 4, 10, 0), ORIGINAL);
    }
}

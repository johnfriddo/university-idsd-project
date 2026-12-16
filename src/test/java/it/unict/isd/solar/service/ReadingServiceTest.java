package it.unict.isd.solar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import it.unict.isd.solar.TestData;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.domain.ReadingMemento;
import it.unict.isd.solar.repository.SolarRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.server.ResponseStatusException;

/** Import, Memento (correction and undo) and Idempotent Receiver on the sample. */
@SpringBootTest
class ReadingServiceTest {

    private static final LocalDate JUNE_4 = LocalDate.of(2017, 6, 4);

    @Autowired
    private ReadingService readings;

    @Autowired
    private AnalysisService analyses;

    @Autowired
    private SolarRepository repository;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void loadSample() {
        TestData.reset(jdbc, readings, analyses);
    }

    // ---------------------------------------------------------------- import

    @Test
    void importsTheSampleOnceWithTheColumnsFoundByName() {
        assertThat(repository.countReadings()).isEqualTo(20);
        assertThat(readings.importIfEmpty(TestData.SAMPLE)).isZero();

        Reading rainy = readings.readingsOf(JUNE_4).getFirst();
        assertThat(rainy.getTime()).isEqualTo(LocalDateTime.of(2017, 6, 4, 10, 0));
        assertThat(rainy.getEnergyWh()).isEqualTo(957);
        assertThat(rainy.getGhi()).isEqualTo(48.3);
        assertThat(rainy.getTemperature()).isEqualTo(16.6);
        assertThat(rainy.isSun()).isTrue();
        assertThat(rainy.getWeatherType()).isEqualTo(5);
        assertThat(readings.readingsOf(LocalDate.of(2017, 6, 3))).isEmpty();
    }

    @Test
    void aMalformedFileImportsNothing(@TempDir Path folder) throws IOException {
        TestData.clear(jdbc);
        Path broken = folder.resolve("broken.csv");
        List<String> lines = Files.readAllLines(TestData.SAMPLE);
        Files.write(broken, List.of(lines.get(0), lines.get(1), lines.get(2).replace(",0,", ",x,")));

        assertThatThrownBy(() -> readings.importIfEmpty(broken)).hasMessageStartingWith("Line 3:");
        assertThat(repository.countReadings()).isZero();
    }

    @Test
    void keepsTheTimesOfTheDatasetThatDoNotExistWithDaylightSavingTime() {
        // the tests run in Europe/Rome, where 2017-03-26 02:00-02:59 does not exist
        readings.create("admin", "r1", new Reading(null, LocalDateTime.of(2017, 3, 26, 2, 0), 0, 0, 5, false, 1, 0));
        readings.create("admin", "r2", new Reading(null, LocalDateTime.of(2017, 3, 26, 3, 0), 0, 0, 5, false, 1, 0));

        assertThat(readings.readingsOf(LocalDate.of(2017, 3, 26))).extracting(Reading::getTime).containsExactly(
                LocalDateTime.of(2017, 3, 26, 2, 0), LocalDateTime.of(2017, 3, 26, 3, 0));
    }

    // ---------------------------------------------------------------- insertion

    @Test
    void insertsAMissingReadingAndUpdatesTheAnalyses() {
        Reading created = readings.create("admin", "r1",
                new Reading(null, LocalDateTime.of(2017, 6, 3, 10, 0), 2000, 150, 18, true, 2, 0));

        assertThat(created.getId()).isNotNull();
        assertThat(analyses.analysis("2017-06").daysWithData()).isEqualTo(4);
        assertThat(repository.findPendingRoot(LocalDate.of(2017, 6, 3))).isPresent();
    }

    @Test
    void rejectsInsertionsAtWrongTimesOrOverAnExistingReading() {
        assertThatThrownBy(() -> readings.create("admin", "r1",
                new Reading(null, LocalDateTime.of(2017, 6, 3, 10, 5), 0, 0, 5, true, 1, 0)))
                .hasMessageContaining("multiple of 15 minutes");
        assertThatThrownBy(() -> readings.create("admin", "r2",
                new Reading(null, LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0),
                        0, 0, 5, true, 1, 0)))
                .hasMessageContaining("future");
        assertThatThrownBy(() -> readings.create("admin", "r3",
                new Reading(null, LocalDateTime.of(2017, 6, 4, 10, 0), 0, 0, 5, true, 1, 0)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
    }

    // ---------------------------------------------------------------- Memento

    @Test
    void aCorrectionSavesAMementoAndUndoRestoresIt() {
        Reading original = readings.readingsOf(JUNE_4).getFirst();
        String rootBefore = repository.findDayRoot(JUNE_4).orElse(null);

        Reading corrected = readings.correct("admin", "c1", original.getId(), withEnergy(original, 1057));

        assertThat(corrected.getEnergyWh()).isEqualTo(1057);
        assertThat(corrected.getRevision()).isEqualTo(1);
        assertThat(analyses.analysis("2017-06").totalWh()).isEqualTo(50453 + 100);
        assertThat(repository.findPendingRoot(JUNE_4)).isPresent().get().isNotEqualTo(rootBefore);
        List<ReadingMemento> history = readings.history(original.getId());
        assertThat(history).singleElement().satisfies(memento -> {
            assertThat(memento.revision()).isZero();
            assertThat(memento.energyWh()).isEqualTo(957);
            assertThat(memento.changedBy()).isEqualTo("admin");
        });

        Reading restored = readings.undo("admin", "u1", original.getId());

        assertThat(restored.getEnergyWh()).isEqualTo(957);
        assertThat(restored.getRevision()).isZero();
        assertThat(readings.history(original.getId())).isEmpty();
        assertThat(analyses.analysis("2017-06").totalWh()).isEqualTo(50453);
        assertThatThrownBy(() -> readings.undo("admin", "u2", original.getId()))
                .hasMessageContaining("no correction to undo");
    }

    @Test
    void keepsAStackOfCorrectionsNewestFirst() {
        Reading reading = readings.readingsOf(JUNE_4).getFirst();
        readings.correct("admin", "c1", reading.getId(), withEnergy(reading, 1000));
        readings.correct("admin", "c2", reading.getId(), withEnergy(reading, 1100));

        assertThat(readings.history(reading.getId())).extracting(ReadingMemento::revision, ReadingMemento::energyWh)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1, 1000),
                        org.assertj.core.groups.Tuple.tuple(0, 957));
        assertThat(readings.undo("admin", "u1", reading.getId()).getEnergyWh()).isEqualTo(1000);
    }

    @Test
    void rejectsACorrectionThatChangesNothingOrAMissingReading() {
        Reading reading = readings.readingsOf(JUNE_4).getFirst();

        assertThatThrownBy(() -> readings.correct("admin", "c1", reading.getId(), reading))
                .hasMessageContaining("equal to the current ones");
        assertThatThrownBy(() -> readings.correct("admin", "c2", 999_999, reading))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(404));
    }

    // ---------------------------------------------------------------- Idempotent Receiver

    @Test
    void aRepeatedRequestIsAppliedOnlyOnce() {
        Reading reading = readings.readingsOf(JUNE_4).getFirst();

        Reading first = readings.correct("admin", "same-id", reading.getId(), withEnergy(reading, 1000));
        Reading again = readings.correct("admin", "same-id", reading.getId(), withEnergy(reading, 1000));

        assertThat(again.getRevision()).isEqualTo(first.getRevision()).isEqualTo(1);
        assertThat(readings.history(reading.getId())).hasSize(1);

        Reading created = readings.create("admin", "new-id",
                new Reading(null, LocalDateTime.of(2017, 6, 3, 10, 0), 2000, 150, 18, true, 2, 0));
        assertThat(readings.create("admin", "new-id",
                new Reading(null, LocalDateTime.of(2017, 6, 3, 10, 0), 2000, 150, 18, true, 2, 0)).getId())
                .isEqualTo(created.getId());
        assertThat(repository.countReadings()).isEqualTo(21);
    }

    @Test
    void theRequestIdsOfDifferentUsersDoNotCollide() {
        Reading reading = readings.readingsOf(JUNE_4).getFirst();
        readings.correct("admin", "id-1", reading.getId(), withEnergy(reading, 1000));
        readings.correct("other-admin", "id-1", reading.getId(), withEnergy(reading, 1100));

        assertThat(readings.history(reading.getId())).hasSize(2);
    }

    @Test
    void everyWriteNeedsARequestId() {
        Reading reading = readings.readingsOf(JUNE_4).getFirst();

        assertThatThrownBy(() -> readings.correct("admin", null, reading.getId(), withEnergy(reading, 1000)))
                .hasMessageContaining("Idempotency-Key");
        assertThatThrownBy(() -> readings.undo("admin", "x".repeat(65), reading.getId()))
                .hasMessageContaining("Idempotency-Key");
    }

    private static Reading withEnergy(Reading reading, int energyWh) {
        return new Reading(null, reading.getTime(), energyWh, reading.getGhi(), reading.getTemperature(),
                reading.isSun(), reading.getWeatherType(), 0);
    }
}

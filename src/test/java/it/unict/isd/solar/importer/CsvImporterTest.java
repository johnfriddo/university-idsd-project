package it.unict.isd.solar.importer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import it.unict.isd.solar.domain.Measurements;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.repository.ReadingRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Imports the sample dataset (20 real readings of 1, 2 and 4 June 2017, with 3 June missing) into the
 * in-memory test database.
 */
@SpringBootTest
class CsvImporterTest {

    private static final Path SAMPLE = Path.of("src/test/resources/readings-sample.csv");
    private static final String HEADER = "Time,Energy delta[Wh],GHI,temp,pressure,humidity,wind_speed,rain_1h,"
            + "snow_1h,clouds_all,isSun,sunlightTime,dayLength,SunlightTime/daylength,weather_type,hour,month";

    @Autowired
    private CsvImporter importer;

    @Autowired
    private ReadingRepository readings;

    @TempDir
    private Path tempDir;

    @BeforeEach
    void emptyDatabase() {
        readings.deleteAllInBatch();
    }

    @Test
    void importsEveryReadingOfTheSample() {
        ImportResult result = importer.importIfEmpty(SAMPLE);

        assertThat(result).isEqualTo(new ImportResult(true, 20));
        assertThat(readings.count()).isEqualTo(20);
    }

    @Test
    void storesTheValuesOfEachReading() {
        importer.importIfEmpty(SAMPLE);

        List<Reading> fourthOfJune = readingsOf(LocalDate.of(2017, 6, 4));

        assertThat(fourthOfJune).hasSize(4);
        Reading first = fourthOfJune.getFirst();
        assertThat(first.getTime()).isEqualTo(LocalDateTime.of(2017, 6, 4, 10, 0));
        assertThat(first.getMeasurements()).isEqualTo(
                new Measurements(957, 48.3, 16.6, 1007, 89, 2.0, 0.92, 0.0, 100, true, 465, 1005, 0.46, 5));
    }

    @Test
    void keepsTheInterruptionOfTheSeries() {
        importer.importIfEmpty(SAMPLE);

        assertThat(readingsOf(LocalDate.of(2017, 6, 1))).hasSize(8);
        assertThat(readingsOf(LocalDate.of(2017, 6, 2))).hasSize(8);
        assertThat(readingsOf(LocalDate.of(2017, 6, 3))).isEmpty();
        assertThat(readingsOf(LocalDate.of(2017, 6, 4))).hasSize(4);
    }

    @Test
    void doesNotImportAgainWhenReadingsArePresent() {
        importer.importIfEmpty(SAMPLE);

        ImportResult second = importer.importIfEmpty(SAMPLE);

        assertThat(second).isEqualTo(new ImportResult(false, 20));
        assertThat(readings.count()).isEqualTo(20);
    }

    @Test
    void importsNothingWhenALineIsMalformed() throws IOException {
        // More than one chunk of valid lines, so some readings are already written when the bad line is found
        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        LocalDateTime time = LocalDateTime.of(2017, 1, 1, 0, 0);
        for (int i = 0; i < CsvImporter.CHUNK_SIZE + 500; i++) {
            lines.add(time.toString().replace('T', ' ') + ":00,0,0.0,1.6,1021,100,4.9,0.0,0.0,100,0,0,450,0.0,4,0,1");
            time = time.plusMinutes(15);
        }
        lines.add("2017-01-16 15:00:00,not-a-number,0.0,1.6,1021,100,4.9,0.0,0.0,100,0,0,450,0.0,4,15,1");
        Path broken = Files.write(tempDir.resolve("broken.csv"), lines);

        assertThatThrownBy(() -> importer.importIfEmpty(broken))
                .isInstanceOf(CsvFormatException.class)
                .hasMessageContaining("Line " + lines.size());
        assertThat(readings.count()).isZero();
    }

    @Test
    void keepsTimesThatDoNotExistInTheLocalTimeZone() throws IOException {
        // On 26 March 2017 Italian clocks jumped from 02:00 to 03:00, but the dataset has no daylight saving
        // time: 02:00-02:45 are real readings and must not be shifted onto 03:00 (tests run in Europe/Rome)
        Path dstNight = Files.write(tempDir.resolve("dst.csv"), List.of(
                HEADER,
                "2017-03-26 02:00:00,0,0.0,2.1,1030,85,1.5,0.0,0.0,0,0,0,765,0.0,1,2,3",
                "2017-03-26 02:30:00,0,0.0,2.1,1030,85,1.5,0.0,0.0,0,0,0,765,0.0,1,2,3",
                "2017-03-26 03:00:00,0,0.0,2.1,1030,85,1.5,0.0,0.0,0,0,0,765,0.0,1,3,3"));

        importer.importIfEmpty(dstNight);

        assertThat(readingsOf(LocalDate.of(2017, 3, 26)))
                .extracting(Reading::getTime)
                .containsExactly(
                        LocalDateTime.of(2017, 3, 26, 2, 0),
                        LocalDateTime.of(2017, 3, 26, 2, 30),
                        LocalDateTime.of(2017, 3, 26, 3, 0));
    }

    @Test
    void rejectsAnEmptyFile() throws IOException {
        Path empty = Files.writeString(tempDir.resolve("empty.csv"), "");

        assertThatThrownBy(() -> importer.importIfEmpty(empty))
                .isInstanceOf(CsvFormatException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void reportsAMissingFile() {
        assertThatThrownBy(() -> importer.importIfEmpty(tempDir.resolve("missing.csv")))
                .isInstanceOf(UncheckedIOException.class);
    }

    private List<Reading> readingsOf(LocalDate day) {
        return readings.findByTimeGreaterThanEqualAndTimeLessThanOrderByTime(
                day.atStartOfDay(), day.plusDays(1).atStartOfDay());
    }
}

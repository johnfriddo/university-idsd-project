package it.unict.isd.solar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import it.unict.isd.solar.TestData;
import it.unict.isd.solar.domain.Reading;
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

/** Import of the sample. */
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
}

package it.unict.isd.solar.importer;

import static org.assertj.core.api.Assertions.assertThat;

import it.unict.isd.solar.domain.PeriodSummary;
import it.unict.isd.solar.repository.ReadingRepository;
import it.unict.isd.solar.service.AnalysisService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

/** The server imports the dataset by itself when it starts, if enabled. */
@SpringBootTest(properties = {
        "solar.dataset.import-on-startup=true",
        "spring.datasource.url=jdbc:h2:mem:solar-startup-test;DB_CLOSE_DELAY=-1"
})
@DirtiesContext
class DatasetImportRunnerTest {

    @Autowired
    private ReadingRepository readings;

    @Autowired
    private AnalysisService analyses;

    @Test
    void importsTheDatasetAndComputesTheAnalysesAtStartup() {
        assertThat(readings.count()).isEqualTo(20);
        assertThat(analyses.periods()).extracting(PeriodSummary::getPeriodId)
                .containsExactly("all", "2017", "2017-06");
    }
}

package it.unict.isd.solar.importer;

import it.unict.isd.solar.service.AnalysisService;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * When the server starts, imports the dataset and computes the analyses, unless disabled with
 * {@code solar.dataset.import-on-startup}. Both steps run only once: later starts find the data in the database.
 */
@Component
@ConditionalOnProperty(name = "solar.dataset.import-on-startup", havingValue = "true")
public class DatasetImportRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatasetImportRunner.class);

    private final CsvImporter importer;
    private final AnalysisService analyses;
    private final Path datasetPath;

    public DatasetImportRunner(CsvImporter importer, AnalysisService analyses,
            @Value("${solar.dataset.path}") Path datasetPath) {
        this.importer = importer;
        this.analyses = analyses;
        this.datasetPath = datasetPath;
    }

    @Override
    public void run(ApplicationArguments args) {
        long start = System.nanoTime();
        ImportResult result = importer.importIfEmpty(datasetPath);
        if (result.performed()) {
            log.info("Imported {} readings from {} in {} ms", result.readings(), datasetPath, millisSince(start));
        } else {
            log.info("Dataset import skipped: the database already holds {} readings", result.readings());
        }

        if (result.performed() || !analyses.hasResults()) {
            start = System.nanoTime();
            analyses.computeAll();
            log.info("Computed the analyses of every period in {} ms", millisSince(start));
        } else {
            log.info("Analyses already computed");
        }
    }

    private static long millisSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}

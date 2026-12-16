package it.unict.isd.solar;

import it.unict.isd.solar.service.AnalysisService;
import it.unict.isd.solar.service.ReadingService;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * Starts the server. At startup it imports the dataset if the database is empty and computes the analyses once.
 */
@SpringBootApplication
public class SolarApplication {

    private static final Logger log = LoggerFactory.getLogger(SolarApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(SolarApplication.class, args);
    }

    @Bean
    ApplicationRunner startup(ReadingService readings, AnalysisService analyses,
            @Value("${solar.dataset.import-on-startup}") boolean importOnStartup,
            @Value("${solar.dataset.path}") Path dataset) {
        return arguments -> {
            if (!importOnStartup) {
                return;
            }
            int imported = readings.importIfEmpty(dataset);
            if (imported > 0 || analyses.periods().isEmpty()) {
                log.info("Imported {} readings from {}; computing the analyses", imported, dataset);
                analyses.computeAll();
            }
        };
    }
}

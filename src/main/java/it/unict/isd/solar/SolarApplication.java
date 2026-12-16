package it.unict.isd.solar;

import it.unict.isd.solar.security.AuthService;
import it.unict.isd.solar.service.AnalysisService;
import it.unict.isd.solar.service.AnchorService;
import it.unict.isd.solar.service.ReadingService;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Starts the server. At startup it creates the demo users, imports the dataset if the database is empty, computes
 * the analyses once, records the root of every day and starts anchoring them on the blockchain.
 */
@SpringBootApplication
@EnableScheduling
public class SolarApplication {

    private static final Logger log = LoggerFactory.getLogger(SolarApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(SolarApplication.class, args);
    }

    @Bean
    ApplicationRunner startup(AuthService auth, ReadingService readings, AnalysisService analyses,
            AnchorService anchors, @Value("${solar.dataset.import-on-startup}") boolean importOnStartup,
            @Value("${solar.dataset.path}") Path dataset) {
        return arguments -> {
            auth.createDemoUsers();
            if (!importOnStartup) {
                return;
            }
            int imported = readings.importIfEmpty(dataset);
            if (imported > 0 || analyses.periods().isEmpty()) {
                log.info("Imported {} readings from {}; computing the analyses", imported, dataset);
                analyses.computeAll();
            }
            anchors.recordMissingDays();
            anchors.sendInBackground();
        };
    }
}

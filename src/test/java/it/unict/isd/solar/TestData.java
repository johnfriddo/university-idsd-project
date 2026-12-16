package it.unict.isd.solar;

import it.unict.isd.solar.service.AnalysisService;
import it.unict.isd.solar.service.ReadingService;
import java.nio.file.Path;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The test sample ({@code readings-sample.csv}): 20 real readings of 1, 2 and 4 June 2017, with 3 June missing.
 *
 * <pre>
 * day         hour  energy (Wh)                  mean GHI of the hour
 * 2017-06-01  02    0 + 0 + 0 + 0 = 0            (0 + 0 + 0 + 1.6) / 4 = 0.4      (the first two at night)
 *             10    3317+3310+3533+3807 = 13967  774.0 / 4 = 193.5                weather 3
 * 2017-06-02  10    4043+4129+3998+4251 = 16421  843.3 / 4 = 210.825              weather 3
 *             11    4048+4198+4126+4006 = 16378  858.5 / 4 = 214.625              weather 2
 * 2017-06-04  10    957+941+901+888 = 3687       203.6 / 4 = 50.9                 weather 5 (rain)
 * </pre>
 */
public final class TestData {

    public static final Path SAMPLE = Path.of("src/test/resources/readings-sample.csv");

    private TestData() {
    }

    /** Empties every table and loads the sample with its analyses, as after the first start. */
    public static void reset(JdbcClient jdbc, ReadingService readings, AnalysisService analyses) {
        clear(jdbc);
        readings.importIfEmpty(SAMPLE);
        analyses.computeAll();
    }

    /** Empties every table except the users. */
    public static void clear(JdbcClient jdbc) {
        for (String table : List.of("processed_request", "reading_memento", "day_anchor", "analysis", "reading")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
    }
}

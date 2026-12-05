package it.unict.isd.solar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.importer.CsvImporter;
import it.unict.isd.solar.repository.ReadingMementoRepository;
import it.unict.isd.solar.repository.ReadingRepository;
import it.unict.isd.solar.security.Role;
import it.unict.isd.solar.security.TokenService;
import it.unict.isd.solar.service.AnalysisService;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Insertion, correction, history and undo of the readings through the whole server, on the test sample. The
 * corrected reading is that of 2017-06-04 10:00 (957 Wh); June 2017 totals 50453 Wh.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ReadingWriteIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TokenService tokens;

    @Autowired
    private CsvImporter importer;

    @Autowired
    private AnalysisService analyses;

    @Autowired
    private ReadingRepository readings;

    @Autowired
    private ReadingMementoRepository mementos;

    private long readingId;

    @BeforeEach
    void loadSample() {
        mementos.deleteAllInBatch();
        readings.deleteAllInBatch();
        importer.importIfEmpty(Path.of("src/test/resources/readings-sample.csv"));
        analyses.computeAll();
        readingId = readings.findByTimeGreaterThanEqualAndTimeLessThanOrderByTime(
                LocalDateTime.of(2017, 6, 4, 10, 0), LocalDateTime.of(2017, 6, 4, 10, 1)).getFirst().getId();
    }

    // ---------------------------------------------------------------- correction (UC13)

    @Test
    void correctsAReadingAndRecomputesTheAnalyses() throws Exception {
        send(Role.ADMIN, put("/api/readings/" + readingId), correction(UUID.randomUUID(), 1957))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reading.id").value(readingId))
                .andExpect(jsonPath("$.reading.values.energyWh").value(1957))
                .andExpect(jsonPath("$.reading.values.rain1h").value(0.92))
                .andExpect(jsonPath("$.reading.revision").value(1));

        expectJuneTotal(50453 + 1000);
        send(Role.ADMIN, get("/api/periods/2017-06/production"), null)
                .andExpect(jsonPath("$.days[2].date").value("2017-06-04"))
                .andExpect(jsonPath("$.days[2].energyWh").value(3687 + 1000));
    }

    @Test
    void aRepeatedCorrectionIsAppliedOnlyOnce() throws Exception {
        String body = correction(UUID.randomUUID(), 1957);

        String first = send(Role.ADMIN, put("/api/readings/" + readingId), body)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String repeated = send(Role.ADMIN, put("/api/readings/" + readingId), body)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(repeated).isEqualTo(first);
        expectJuneTotal(50453 + 1000);
        history(Role.ADMIN).andExpect(jsonPath("$.revisions", hasSize(1)));
    }

    @Test
    void keepsEveryPreviousStateInTheHistoryNewestFirst() throws Exception {
        send(Role.ADMIN, put("/api/readings/" + readingId), correction(UUID.randomUUID(), 1957));
        send(Role.ADMIN, put("/api/readings/" + readingId), correction(UUID.randomUUID(), 2957));

        history(Role.ANALYST)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current.values.energyWh").value(2957))
                .andExpect(jsonPath("$.current.revision").value(2))
                .andExpect(jsonPath("$.revisions", hasSize(2)))
                .andExpect(jsonPath("$.revisions[0].revision").value(1))
                .andExpect(jsonPath("$.revisions[0].previousValues.energyWh").value(1957))
                .andExpect(jsonPath("$.revisions[0].changedBy").value("admin"))
                .andExpect(jsonPath("$.revisions[0].changedAt").isString())
                .andExpect(jsonPath("$.revisions[1].revision").value(0))
                .andExpect(jsonPath("$.revisions[1].previousValues.energyWh").value(957));
    }

    // ---------------------------------------------------------------- undo (UC14)

    @Test
    void undoRestoresThePreviousStateOnceEvenIfRepeated() throws Exception {
        send(Role.ADMIN, put("/api/readings/" + readingId), correction(UUID.randomUUID(), 1957));
        send(Role.ADMIN, put("/api/readings/" + readingId), correction(UUID.randomUUID(), 2957));
        String undo = "{\"requestId\": \"" + UUID.randomUUID() + "\"}";

        send(Role.ADMIN, post("/api/readings/" + readingId + "/undo"), undo)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reading.values.energyWh").value(1957))
                .andExpect(jsonPath("$.reading.revision").value(1));
        // the same undo sent again does not undo the first correction too
        send(Role.ADMIN, post("/api/readings/" + readingId + "/undo"), undo)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reading.revision").value(1));
        expectJuneTotal(50453 + 1000);

        send(Role.ADMIN, post("/api/readings/" + readingId + "/undo"), "{\"requestId\": \"" + UUID.randomUUID() + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reading.values.energyWh").value(957))
                .andExpect(jsonPath("$.reading.revision").value(0));
        expectJuneTotal(50453);
        history(Role.ADMIN).andExpect(jsonPath("$.revisions", hasSize(0)));
    }

    @Test
    void thereIsNothingToUndoOnAnUncorrectedReading() throws Exception {
        send(Role.ADMIN, post("/api/readings/" + readingId + "/undo"), "{\"requestId\": \"" + UUID.randomUUID() + "\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.message").value("Reading " + readingId + " has no correction to undo"));
    }

    // ---------------------------------------------------------------- insertion (UC12)

    @Test
    void insertsAMissingReadingOnce() throws Exception {
        String body = insertion(UUID.randomUUID(), "2017-06-03T10:00:00", 2000);

        String created = send(Role.ADMIN, post("/api/readings"), body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reading.time").value("2017-06-03T10:00:00"))
                .andExpect(jsonPath("$.reading.values.energyWh").value(2000))
                .andExpect(jsonPath("$.reading.revision").value(0))
                .andReturn().getResponse().getContentAsString();
        String repeated = send(Role.ADMIN, post("/api/readings"), body)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(repeated).isEqualTo(created);
        assertThat(readings.count()).isEqualTo(21);
        send(Role.ADMIN, get("/api/periods/2017-06/production"), null)
                .andExpect(jsonPath("$.totalEnergyWh").value(50453 + 2000))
                .andExpect(jsonPath("$.daysWithData").value(4))
                .andExpect(jsonPath("$.days[2].date").value("2017-06-03"));
    }

    @Test
    void refusesASecondReadingAtTheSameTimeOrATimeOffTheGrid() throws Exception {
        send(Role.ADMIN, post("/api/readings"), insertion(UUID.randomUUID(), "2017-06-04T10:00:00", 2000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A reading at 2017-06-04T10:00 already exists"));
        send(Role.ADMIN, post("/api/readings"), insertion(UUID.randomUUID(), "2017-06-03T10:07:00", 2000))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("A reading starts at a multiple of 15 minutes: 2017-06-03T10:07"));
    }

    // ---------------------------------------------------------------- errors

    @Test
    void refusesARequestIdReusedForAnotherRequest() throws Exception {
        UUID id = UUID.randomUUID();
        send(Role.ADMIN, put("/api/readings/" + readingId), correction(id, 1957)).andExpect(status().isOk());

        send(Role.ADMIN, put("/api/readings/" + readingId), correction(id, 2957))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("requestId " + id + " was already used for a different request"));
        expectJuneTotal(50453 + 1000);
    }

    @Test
    void validatesTheRequest() throws Exception {
        send(Role.ADMIN, put("/api/readings/" + readingId),
                correction(UUID.randomUUID(), 1957).replace("\"humidity\": 89", "\"humidity\": 150"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Field 'values.humidity' must be less than or equal to 100"));
        send(Role.ADMIN, put("/api/readings/" + readingId), "{\"values\": " + values(1957) + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Field 'requestId' must not be null"));
        send(Role.ADMIN, put("/api/readings/" + readingId), correction(UUID.randomUUID(), 957))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The new values are equal to the current ones"));
    }

    @Test
    void reportsAnUnknownReading() throws Exception {
        send(Role.ADMIN, put("/api/readings/999999999"), correction(UUID.randomUUID(), 1957))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("No reading with id 999999999"));
        send(Role.ADMIN, get("/api/readings/999999999/history"), null).andExpect(status().isNotFound());
    }

    @Test
    void onlyTheAdministratorWritesAndOnlyAnalystsReadTheHistory() throws Exception {
        send(Role.ANALYST, put("/api/readings/" + readingId), correction(UUID.randomUUID(), 1957))
                .andExpect(status().isForbidden());
        send(Role.ANALYST, post("/api/readings"), insertion(UUID.randomUUID(), "2017-06-03T10:00:00", 2000))
                .andExpect(status().isForbidden());
        history(Role.ANALYST).andExpect(status().isOk());
        history(Role.USER).andExpect(status().isForbidden());

        Reading unchanged = readings.findById(readingId).orElseThrow();
        assertThat(unchanged.getMeasurements().energyWh()).isEqualTo(957);
    }

    // ---------------------------------------------------------------- helpers

    private void expectJuneTotal(long total) throws Exception {
        send(Role.USER, get("/api/periods/2017-06/production"), null)
                .andExpect(jsonPath("$.totalEnergyWh").value(total));
    }

    private ResultActions history(Role role) throws Exception {
        return send(role, get("/api/readings/" + readingId + "/history"), null);
    }

    private ResultActions send(Role role, MockHttpServletRequestBuilder request, String body) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(role.name().toLowerCase(), role).token());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    private static String correction(UUID requestId, int energyWh) {
        return "{\"requestId\": \"" + requestId + "\", \"values\": " + values(energyWh) + "}";
    }

    private static String insertion(UUID requestId, String time, int energyWh) {
        return "{\"requestId\": \"" + requestId + "\", \"time\": \"" + time + "\", \"values\": " + values(energyWh)
                + "}";
    }

    /** The values of the reading of 2017-06-04 10:00, with the given energy. */
    private static String values(int energyWh) {
        return """
                {"energyWh": %d, "ghi": 48.3, "temperature": 16.6, "pressure": 1007, "humidity": 89,
                 "windSpeed": 2.0, "rain1h": 0.92, "snow1h": 0.0, "cloudsAll": 100, "isSun": true,
                 "sunlightMinutes": 465, "dayLengthMinutes": 1005, "sunlightRatio": 0.46, "weatherType": 5}"""
                .formatted(energyWh);
    }
}

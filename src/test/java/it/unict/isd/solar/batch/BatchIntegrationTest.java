package it.unict.isd.solar.batch;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.unict.isd.solar.domain.Measurements;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.importer.CsvImporter;
import it.unict.isd.solar.repository.ReadingRepository;
import it.unict.isd.solar.security.Role;
import it.unict.isd.solar.security.TokenService;
import it.unict.isd.solar.service.AnalysisService;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * POST /api/batch through the whole server, on the test sample (1, 2 and 4 June 2017) plus one reading of
 * 1 June 2018 with 1000 Wh, so that June 2018 can be compared with June 2017.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BatchIntegrationTest {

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

    @BeforeEach
    void loadSample() {
        readings.deleteAllInBatch();
        importer.importIfEmpty(Path.of("src/test/resources/readings-sample.csv"));
        readings.save(new Reading(LocalDateTime.of(2018, 6, 1, 12, 0),
                new Measurements(1000, 100.0, 25.0, 1015, 50, 2.0, 0.0, 0.0, 5, true, 600, 900, 0.66, 1)));
        analyses.computeAll();
    }

    @Test
    void answersEveryRequestOfAMixedBatchEvenWhenSomeFail() throws Exception {
        String batch = """
                {"requests": [
                  {"requestId": "days",    "type": "BEST_DAYS",              "params": {"period": "2017-06", "limit": "2"}},
                  {"requestId": "month",   "type": "BEST_MONTH",             "params": {"period": "all"}},
                  {"requestId": "compare", "type": "MONTH_VS_PREVIOUS_YEAR", "params": {"month": "2018-06"}},
                  {"requestId": "nodata",  "type": "MONTH_VS_PREVIOUS_YEAR", "params": {"month": "2017-06"}},
                  {"requestId": "weather", "type": "BEST_WEATHER",           "params": {"period": "2017"}},
                  {"requestId": "what",    "type": "WORST_DAYS",             "params": {}}
                ]}""";

        send(batch, Role.USER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responses", hasSize(6)))
                // best days of June 2017
                .andExpect(jsonPath("$.responses[0].requestId").value("days"))
                .andExpect(jsonPath("$.responses[0].status").value("OK"))
                .andExpect(jsonPath("$.responses[0].result", hasSize(2)))
                .andExpect(jsonPath("$.responses[0].result[0].date").value("2017-06-02"))
                .andExpect(jsonPath("$.responses[0].result[0].value").value(32799.0))
                .andExpect(jsonPath("$.responses[0].result[1].date").value("2017-06-01"))
                .andExpect(jsonPath("$.responses[0].error").isEmpty())
                // best month of the whole dataset
                .andExpect(jsonPath("$.responses[1].status").value("OK"))
                .andExpect(jsonPath("$.responses[1].result.month").value("2017-06"))
                .andExpect(jsonPath("$.responses[1].result.totalEnergyWh").value(50453))
                // June 2018 against June 2017: (1000 - 50453) / 50453 = -98.02%
                .andExpect(jsonPath("$.responses[2].status").value("OK"))
                .andExpect(jsonPath("$.responses[2].result.month").value("2018-06"))
                .andExpect(jsonPath("$.responses[2].result.totalEnergyWh").value(1000))
                .andExpect(jsonPath("$.responses[2].result.previousMonth").value("2017-06"))
                .andExpect(jsonPath("$.responses[2].result.previousTotalEnergyWh").value(50453))
                .andExpect(jsonPath("$.responses[2].result.changePercent", closeTo(-98.018, 0.001)))
                // June 2016 has no data
                .andExpect(jsonPath("$.responses[3].status").value("ERROR"))
                .andExpect(jsonPath("$.responses[3].result").isEmpty())
                .andExpect(jsonPath("$.responses[3].error.status").value(404))
                .andExpect(jsonPath("$.responses[3].error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.responses[3].error.message").value("No data for period '2016-06'"))
                // a user may not see the weather analysis: only this request is refused
                .andExpect(jsonPath("$.responses[4].status").value("ERROR"))
                .andExpect(jsonPath("$.responses[4].error.status").value(403))
                .andExpect(jsonPath("$.responses[4].error.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.responses[4].error.message").value("Permission READ_WEATHER_ANALYSIS required"))
                // unknown type
                .andExpect(jsonPath("$.responses[5].status").value("ERROR"))
                .andExpect(jsonPath("$.responses[5].error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.responses[5].error.message").value("Unknown suggestion type 'WORST_DAYS'"));
    }

    @Test
    void givesTheWeatherSuggestionToAnAnalyst() throws Exception {
        // daytime averages of 2017: partly cloudy 16378/6 = 2729.67, cloudy 30388/8 = 3798.5, precipitation 921.75
        send("""
                {"requests": [{"requestId": "w", "type": "BEST_WEATHER", "params": {"period": "2017"}}]}""",
                Role.ANALYST)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responses[0].status").value("OK"))
                .andExpect(jsonPath("$.responses[0].result.weatherType").value(3))
                .andExpect(jsonPath("$.responses[0].result.condition").value("CLOUDY"))
                .andExpect(jsonPath("$.responses[0].result.averageEnergyWh").value(3798.5));
    }

    @Test
    void usesTenDaysWhenTheLimitIsMissing() throws Exception {
        send("""
                {"requests": [{"requestId": "d", "type": "BEST_DAYS", "params": {"period": "all"}}]}""", Role.USER)
                .andExpect(jsonPath("$.responses[0].status").value("OK"))
                .andExpect(jsonPath("$.responses[0].result", hasSize(4)));
    }

    @Test
    void explainsTheWrongParametersOfEachRequest() throws Exception {
        String batch = """
                {"requests": [
                  {"requestId": "1", "type": "BEST_MONTH", "params": {"period": "2017-06"}},
                  {"requestId": "2", "type": "BEST_DAYS",  "params": {"period": "all", "limit": "0"}},
                  {"requestId": "3", "type": "BEST_DAYS",  "params": {"period": "all", "limit": "ten"}},
                  {"requestId": "4", "type": "BEST_DAYS"},
                  {"requestId": "5", "type": "MONTH_VS_PREVIOUS_YEAR", "params": {"month": "2018-6"}},
                  {"requestId": "6", "type": "BEST_MONTH", "params": {"period": "2017-6"}},
                  {"requestId": "7", "type": "BEST_MONTH", "params": {"period": "2015"}}
                ]}""";

        send(batch, Role.ADMIN)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responses[0].error.message").value(
                        "The best month is defined for the whole dataset or a year, not for 2017-06"))
                .andExpect(jsonPath("$.responses[1].error.message").value("The limit must be between 1 and 50: 0"))
                .andExpect(jsonPath("$.responses[2].error.message").value(
                        "Parameter 'limit' is not an integer: 'ten'"))
                .andExpect(jsonPath("$.responses[3].error.message").value("Missing parameter 'period'"))
                .andExpect(jsonPath("$.responses[4].error.message").value(
                        "Parameter 'month' is not a month like 2019-06: '2018-6'"))
                .andExpect(jsonPath("$.responses[5].error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.responses[6].error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.responses[*].status",
                        org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is("ERROR"))))
                .andExpect(jsonPath("$.responses[0:6].error.status",
                        org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is(400))));
    }

    @Test
    void refusesTheWholeBatchWhenTwoRequestsShareAnId() throws Exception {
        send("""
                {"requests": [
                  {"requestId": "a", "type": "BEST_MONTH", "params": {"period": "all"}},
                  {"requestId": "a", "type": "BEST_MONTH", "params": {"period": "2017"}}
                ]}""", Role.USER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("Duplicate requestId 'a'"));
    }

    @Test
    void refusesAnEmptyATooLongOrAnIncompleteBatch() throws Exception {
        String request = "{\"requestId\": \"%d\", \"type\": \"BEST_MONTH\", \"params\": {\"period\": \"all\"}}";
        String tooMany = IntStream.rangeClosed(1, 21).mapToObj(i -> request.formatted(i))
                .collect(Collectors.joining(",", "{\"requests\": [", "]}"));

        send("{\"requests\": []}", Role.USER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Field 'requests' size must be between 1 and 20"));
        send(tooMany, Role.USER).andExpect(status().isBadRequest());
        send("{}", Role.USER).andExpect(status().isBadRequest());
        send("{\"requests\": [{\"type\": \"BEST_MONTH\"}]}", Role.USER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Field 'requests[0].requestId' must not be blank"));
    }

    @Test
    void needsAToken() throws Exception {
        mvc.perform(post("/api/batch").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requests\": [{\"requestId\": \"a\", \"type\": \"BEST_MONTH\"}]}"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions send(String batch, Role role) throws Exception {
        String token = tokens.issue(role.name().toLowerCase(), role).token();
        return mvc.perform(post("/api/batch")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(batch));
    }
}

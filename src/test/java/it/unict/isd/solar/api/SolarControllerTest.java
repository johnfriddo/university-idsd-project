package it.unict.isd.solar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.unict.isd.solar.TestData;
import it.unict.isd.solar.repository.SolarRepository;
import it.unict.isd.solar.service.AnalysisService;
import it.unict.isd.solar.service.ReadingService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The whole server through HTTP (controller, Reference Monitor, facade, services, database) on the sample of
 * {@link TestData}: login, authorization of the three roles, analyses, Request Batch, writes and verification.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SolarControllerTest {

    private static final Map<String, String> TOKENS = new HashMap<>();
    private static final String READING_JSON = """
            {"time": "2017-06-03T10:00:00", "energyWh": 2000, "ghi": 150.5, "temperature": 18, "sun": true,
             "weatherType": 2}""";

    @Autowired
    private MockMvc mvc;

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

    // ---------------------------------------------------------------- authentication

    @Test
    void theLoginWithHttpBasicGivesAToken() throws Exception {
        String token = mvc.perform(post("/api/auth/login").header(HttpHeaders.AUTHORIZATION, basic("user", "user-pass")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(token.split("\\.")).hasSize(3);
    }

    @Test
    void wrongOrMissingCredentialsGet401() throws Exception {
        mvc.perform(post("/api/auth/login").header(HttpHeaders.AUTHORIZATION, basic("user", "wrong")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid username or password"));
        mvc.perform(post("/api/auth/login")).andExpect(status().isUnauthorized());
    }

    @Test
    void everyOtherEndpointNeedsAValidToken() throws Exception {
        mvc.perform(get("/api/periods")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/periods").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid token"));
    }

    // ---------------------------------------------------------------- authorization (RBAC)

    @Test
    void aUserSeesTheAggregatesButNotTheWeatherNorTheReadings() throws Exception {
        mvc.perform(as("user", get("/api/reports/2017-06"))).andExpect(status().isOk());
        mvc.perform(as("user", get("/api/reports/2017-06/weather")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Role ANALYST required"));
        mvc.perform(as("user", get("/api/readings").param("day", "2017-06-04"))).andExpect(status().isForbidden());
        mvc.perform(as("user", get("/api/anchors/2017-06-04"))).andExpect(status().isForbidden());
    }

    @Test
    void anAnalystReadsButCannotWrite() throws Exception {
        mvc.perform(as("analyst", get("/api/reports/2017-06/weather")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.3").value(closeTo(3798.5, 1e-9)));
        mvc.perform(as("analyst", get("/api/readings").param("day", "2017-06-04")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)));
        mvc.perform(as("analyst", post("/api/readings").header("Idempotency-Key", "k1")
                        .contentType(MediaType.APPLICATION_JSON).content(READING_JSON)))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- analyses

    @Test
    void listsThePeriodsAndReturnsAllTheAnalysesOfOneInOneCall() throws Exception {
        mvc.perform(as("user", get("/api/periods")))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"all\", \"2017\", \"2017-06\"]"));
        mvc.perform(as("user", get("/api/reports/2017-06")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstDay").value("2017-06-01"))
                .andExpect(jsonPath("$.totalWh").value(50453))
                .andExpect(jsonPath("$.daysWithData").value(3))
                .andExpect(jsonPath("$.dailyWh.['2017-06-02']").value(32799.0))
                .andExpect(jsonPath("$.hourlyAverageWh.11").value(16378.0))
                .andExpect(jsonPath("$.topProductionHours.['2017-06-02T10:00']").value(16421.0))
                .andExpect(jsonPath("$.previousYearWh").value(nullValue()))
                .andExpect(jsonPath("$.weatherAverageWh").doesNotExist());
    }

    @Test
    void malformedRequestsGet400AndMissingPeriods404() throws Exception {
        mvc.perform(as("user", get("/api/reports/2017-13"))).andExpect(status().isBadRequest());
        mvc.perform(as("user", get("/api/reports/2018"))).andExpect(status().isNotFound());
        mvc.perform(as("analyst", get("/api/readings").param("day", "4 June"))).andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- Request Batch

    @Test
    void aBatchAnswersEveryRequestEvenWhenSomeFail() throws Exception {
        mvc.perform(as("user", post("/api/batch").contentType(MediaType.APPLICATION_JSON).content("""
                        [{"requestId": "r1", "type": "BEST_DAYS", "params": {"period": "all", "limit": "2"}},
                         {"requestId": "r2", "type": "BEST_MONTH", "params": {"period": "2017"}},
                         {"requestId": "r3", "type": "MONTH_VS_PREVIOUS_YEAR", "params": {"month": "2017-06"}},
                         {"requestId": "r4", "type": "BEST_WEATHER", "params": {"period": "all"}},
                         {"requestId": "r5", "type": "UNKNOWN"}]""")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].status").value(200))
                .andExpect(jsonPath("$[0].result.['2017-06-02']").value(32799.0))
                .andExpect(jsonPath("$[1].result.['2017-06']").value(50453.0))
                .andExpect(jsonPath("$[2].status").value(404))
                .andExpect(jsonPath("$[3].status").value(403))
                .andExpect(jsonPath("$[3].error").value("Role ANALYST required"))
                .andExpect(jsonPath("$[4].status").value(400));
        mvc.perform(as("analyst", post("/api/batch").contentType(MediaType.APPLICATION_JSON).content("""
                        [{"requestId": "r1", "type": "BEST_WEATHER", "params": {"period": "all"}}]""")))
                .andExpect(jsonPath("$[0].result.3").value(closeTo(3798.5, 1e-9)));
    }

    @Test
    void aMalformedBatchIsRejectedAsAWhole() throws Exception {
        mvc.perform(as("user", post("/api/batch").contentType(MediaType.APPLICATION_JSON).content("[]")))
                .andExpect(status().isBadRequest());
        mvc.perform(as("user", post("/api/batch").contentType(MediaType.APPLICATION_JSON).content("""
                        [{"requestId": "r1", "type": "BEST_MONTH", "params": {"period": "all"}},
                         {"requestId": "r1", "type": "BEST_MONTH", "params": {"period": "2017"}}]""")))
                .andExpect(status().isBadRequest());
        StringBuilder body = new StringBuilder("[");
        for (int i = 0; i < 21; i++) {
            body.append(i == 0 ? "" : ",").append("{\"requestId\": \"r").append(i).append("\", \"type\": \"BEST_MONTH\"}");
        }
        mvc.perform(as("user", post("/api/batch").contentType(MediaType.APPLICATION_JSON).content(body + "]")))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- writes

    @Test
    void anAdministratorInsertsCorrectsAndRestoresAReading() throws Exception {
        String created = mvc.perform(as("admin", post("/api/readings").header("Idempotency-Key", "k1")
                        .contentType(MediaType.APPLICATION_JSON).content(READING_JSON)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.revision").value(0))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(created.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mvc.perform(as("admin", put("/api/readings/" + id).header("Idempotency-Key", "k2")
                        .contentType(MediaType.APPLICATION_JSON).content(READING_JSON.replace("2000", "2100"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.energyWh").value(2100))
                .andExpect(jsonPath("$.revision").value(1));
        mvc.perform(as("analyst", get("/api/readings/" + id + "/history")))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].energyWh").value(2100))
                .andExpect(jsonPath("$[1].energyWh").value(2000))
                .andExpect(jsonPath("$[1].changedBy").value("admin"));
        mvc.perform(as("admin", post("/api/readings/" + id + "/undo").header("Idempotency-Key", "k3")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.energyWh").value(2000))
                .andExpect(jsonPath("$.revision").value(0));
        mvc.perform(as("user", get("/api/reports/2017-06"))).andExpect(jsonPath("$.daysWithData").value(4));
    }

    @Test
    void aWriteSentTwiceWithTheSameKeyIsAppliedOnce() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(as("admin", post("/api/readings").header("Idempotency-Key", "same")
                            .contentType(MediaType.APPLICATION_JSON).content(READING_JSON)))
                    .andExpect(status().isCreated());
        }
        assertThat(repository.countReadings()).isEqualTo(21);
    }

    @Test
    void writesWithoutKeyOrWithImpossibleValuesAreRejected() throws Exception {
        mvc.perform(as("admin", post("/api/readings").contentType(MediaType.APPLICATION_JSON).content(READING_JSON)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Idempotency-Key")));
        mvc.perform(as("admin", post("/api/readings").header("Idempotency-Key", "k1")
                        .contentType(MediaType.APPLICATION_JSON).content(READING_JSON.replace("\"weatherType\": 2",
                                "\"weatherType\": 9"))))
                .andExpect(status().isBadRequest());
        assertThat(repository.countReadings()).isEqualTo(20);
    }

    // ---------------------------------------------------------------- blockchain

    @Test
    void withoutAContractTheVerificationAnswers503() throws Exception {
        mvc.perform(as("analyst", get("/api/anchors/" + LocalDate.of(2017, 6, 4))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("No EnergyAnchor contract configured"));
    }

    // ---------------------------------------------------------------- helpers

    private MockHttpServletRequestBuilder as(String username, MockHttpServletRequestBuilder request)
            throws Exception {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(username));
    }

    private String token(String username) throws Exception {
        if (!TOKENS.containsKey(username)) {
            TOKENS.put(username, mvc.perform(post("/api/auth/login")
                            .header(HttpHeaders.AUTHORIZATION, basic(username, username + "-pass")))
                    .andReturn().getResponse().getContentAsString());
        }
        return TOKENS.get(username);
    }

    private static String basic(String username, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((username + ":" + password)
                .getBytes(StandardCharsets.UTF_8));
    }
}

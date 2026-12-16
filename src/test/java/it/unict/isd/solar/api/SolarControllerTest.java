package it.unict.isd.solar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.unict.isd.solar.TestData;
import it.unict.isd.solar.service.AnalysisService;
import it.unict.isd.solar.service.ReadingService;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The whole server through HTTP (controller, Reference Monitor, facade, services, database) on the sample of {@link
 * TestData}: login, authorization of the three roles and analyses.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SolarControllerTest {

    private static final Map<String, String> TOKENS = new HashMap<>();
    @Autowired
    private MockMvc mvc;

    @Autowired
    private ReadingService readings;

    @Autowired
    private AnalysisService analyses;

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
    }

    @Test
    void anAnalystReadsTheWeatherAndTheReadings() throws Exception {
        mvc.perform(as("analyst", get("/api/reports/2017-06/weather")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.3").value(closeTo(3798.5, 1e-9)));
        mvc.perform(as("analyst", get("/api/readings").param("day", "2017-06-04")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)));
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

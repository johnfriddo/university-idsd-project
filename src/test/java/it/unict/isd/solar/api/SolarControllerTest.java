package it.unict.isd.solar.api;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.unict.isd.solar.TestData;
import it.unict.isd.solar.service.AnalysisService;
import it.unict.isd.solar.service.ReadingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The whole server through HTTP (controller, facade, services, database) on the sample of {@link TestData}: analyses
 * and readings of a day.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SolarControllerTest {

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

    // ---------------------------------------------------------------- readings and weather

    @Test
    void returnsTheWeatherAnalysisAndTheReadingsOfADay() throws Exception {
        mvc.perform(get("/api/reports/2017-06/weather"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.3").value(closeTo(3798.5, 1e-9)));
        mvc.perform(get("/api/readings").param("day", "2017-06-04"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)));
    }

    // ---------------------------------------------------------------- analyses

    @Test
    void listsThePeriodsAndReturnsAllTheAnalysesOfOneInOneCall() throws Exception {
        mvc.perform(get("/api/periods"))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"all\", \"2017\", \"2017-06\"]"));
        mvc.perform(get("/api/reports/2017-06"))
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
        mvc.perform(get("/api/reports/2017-13")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/reports/2018")).andExpect(status().isNotFound());
        mvc.perform(get("/api/readings").param("day", "4 June")).andExpect(status().isBadRequest());
    }
}

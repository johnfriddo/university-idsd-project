package it.unict.isd.solar.api;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.unict.isd.solar.importer.CsvImporter;
import it.unict.isd.solar.repository.ReadingRepository;
import it.unict.isd.solar.security.Role;
import it.unict.isd.solar.security.TokenService;
import it.unict.isd.solar.service.AnalysisService;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Calls every endpoint through the whole server (controller, facade, services, database) on the test sample:
 * 1, 2 and 4 June 2017. The expected values are those computed by hand in AnalysisCalculatorTest.
 *
 * <p>Every request carries an administrator's token, so that permissions never get in the way here: they are
 * tested in SecurityIntegrationTest.
 */
@SpringBootTest
class ApiIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private TokenService tokens;

    private MockMvc mvc;

    @Autowired
    private CsvImporter importer;

    @Autowired
    private AnalysisService analyses;

    @Autowired
    private ReadingRepository readings;

    @BeforeEach
    void loadSampleAndLogIn() {
        String token = tokens.issue("admin", Role.ADMIN).token();
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .defaultRequest(get("/").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .build();
        readings.deleteAllInBatch();
        importer.importIfEmpty(Path.of("src/test/resources/readings-sample.csv"));
        analyses.computeAll();
    }

    // ---------------------------------------------------------------- periods

    @Test
    void listsThePeriods() throws Exception {
        mvc.perform(get("/api/periods"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.firstDay").value("2017-06-01"))
                .andExpect(jsonPath("$.lastDay").value("2017-06-04"))
                .andExpect(jsonPath("$.periods", hasSize(3)))
                .andExpect(jsonPath("$.periods[0].id").value("all"))
                .andExpect(jsonPath("$.periods[1].id").value("2017"))
                .andExpect(jsonPath("$.periods[1].type").value("YEAR"))
                .andExpect(jsonPath("$.periods[2].id").value("2017-06"))
                .andExpect(jsonPath("$.periods[2].from").value("2017-06-01"))
                .andExpect(jsonPath("$.periods[2].to").value("2017-06-30"));
    }

    // ---------------------------------------------------------------- production

    @Test
    void servesTheProductionReportOfAPeriodInOneResponse() throws Exception {
        mvc.perform(get("/api/periods/2017-06/production"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.id").value("2017-06"))
                .andExpect(jsonPath("$.totalEnergyWh").value(50453))
                .andExpect(jsonPath("$.daysWithData").value(3))
                .andExpect(jsonPath("$.averageDailyEnergyWh", closeTo(16817.67, 0.01)))
                .andExpect(jsonPath("$.hourlyProfile", hasSize(3)))
                .andExpect(jsonPath("$.hourlyProfile[1].hour").value(10))
                .andExpect(jsonPath("$.hourlyProfile[1].averageEnergyWh", closeTo(11358.33, 0.01)))
                .andExpect(jsonPath("$.hourlyProfile[1].daysWithData").value(3))
                .andExpect(jsonPath("$.months", hasSize(1)))
                .andExpect(jsonPath("$.months[0].month").value("2017-06"))
                .andExpect(jsonPath("$.months[0].totalEnergyWh").value(50453))
                .andExpect(jsonPath("$.days", hasSize(3)))
                .andExpect(jsonPath("$.days[0].date").value("2017-06-01"))
                .andExpect(jsonPath("$.days[0].energyWh").value(13967))
                .andExpect(jsonPath("$.days[0].radiation", closeTo(193.9, 1e-9)))
                .andExpect(jsonPath("$.days[2].date").value("2017-06-04"));
    }

    // ---------------------------------------------------------------- rankings

    @Test
    void servesTheFourRankingsOfAPeriod() throws Exception {
        mvc.perform(get("/api/periods/all/rankings").param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.id").value("all"))
                .andExpect(jsonPath("$.topProductionDays", hasSize(2)))
                .andExpect(jsonPath("$.topProductionDays[0].rank").value(1))
                .andExpect(jsonPath("$.topProductionDays[0].date").value("2017-06-02"))
                .andExpect(jsonPath("$.topProductionDays[0].value").value(32799.0))
                .andExpect(jsonPath("$.topProductionHours[0].hourStart").value("2017-06-02T10:00:00"))
                .andExpect(jsonPath("$.topProductionHours[0].value").value(16421.0))
                .andExpect(jsonPath("$.topRadiationDays[0].date").value("2017-06-02"))
                .andExpect(jsonPath("$.topRadiationHours[0].hourStart").value("2017-06-02T11:00:00"))
                .andExpect(jsonPath("$.topRadiationHours[0].value", closeTo(214.625, 1e-9)));
    }

    @Test
    void returnsTenPositionsByDefault() throws Exception {
        // the sample has only 5 hours with data
        mvc.perform(get("/api/periods/all/rankings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topProductionHours", hasSize(5)))
                .andExpect(jsonPath("$.topProductionDays", hasSize(3)));
    }

    // ---------------------------------------------------------------- weather

    @Test
    void servesTheProductionByWeatherCondition() throws Exception {
        mvc.perform(get("/api/periods/2017/weather"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.id").value("2017"))
                .andExpect(jsonPath("$.byWeatherType", hasSize(3)))
                .andExpect(jsonPath("$.byWeatherType[0].weatherType").value(2))
                .andExpect(jsonPath("$.byWeatherType[0].condition").value("PARTLY_CLOUDY"))
                .andExpect(jsonPath("$.byWeatherType[0].readings").value(6))
                .andExpect(jsonPath("$.byWeatherType[2].condition").value("PRECIPITATION"))
                .andExpect(jsonPath("$.byWeatherType[2].averageEnergyWh").value(921.75));
    }

    // ---------------------------------------------------------------- readings

    @Test
    void servesTheReadingsOfADay() throws Exception {
        mvc.perform(get("/api/readings").param("date", "2017-06-04"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2017-06-04"))
                .andExpect(jsonPath("$.readings", hasSize(4)))
                .andExpect(jsonPath("$.readings[0].id").isNumber())
                .andExpect(jsonPath("$.readings[0].time").value("2017-06-04T10:00:00"))
                .andExpect(jsonPath("$.readings[0].values.energyWh").value(957))
                .andExpect(jsonPath("$.readings[0].values.ghi").value(48.3))
                .andExpect(jsonPath("$.readings[0].values.rain1h").value(0.92))
                .andExpect(jsonPath("$.readings[0].values.isSun").value(true))
                .andExpect(jsonPath("$.readings[0].values.weatherType").value(5))
                .andExpect(jsonPath("$.readings[3].time").value("2017-06-04T10:45:00"));
    }

    @Test
    void servesAnEmptyListForADayWithoutReadings() throws Exception {
        mvc.perform(get("/api/readings").param("date", "2017-06-03"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readings", hasSize(0)));
    }

    // ---------------------------------------------------------------- errors

    @Test
    void rejectsAMalformedPeriod() throws Exception {
        expectError(mvc.perform(get("/api/periods/2017-6/production")), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("2017-6")));
    }

    @Test
    void reportsAPeriodWithoutData() throws Exception {
        expectError(mvc.perform(get("/api/periods/2015/production")), 404, "NOT_FOUND");
        expectError(mvc.perform(get("/api/periods/2017-07/rankings")), 404, "NOT_FOUND");
        expectError(mvc.perform(get("/api/periods/2018/weather")), 404, "NOT_FOUND");
    }

    @Test
    void rejectsALimitOutOfRange() throws Exception {
        expectError(mvc.perform(get("/api/periods/all/rankings").param("limit", "0")), 400, "VALIDATION_ERROR");
        expectError(mvc.perform(get("/api/periods/all/rankings").param("limit", "51")), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("limit")));
        expectError(mvc.perform(get("/api/periods/all/rankings").param("limit", "ten")), 400, "VALIDATION_ERROR");
    }

    @Test
    void rejectsAMissingOrMalformedDate() throws Exception {
        expectError(mvc.perform(get("/api/readings")), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.message").value("Missing parameter 'date'"));
        expectError(mvc.perform(get("/api/readings").param("date", "04/06/2017")), 400, "VALIDATION_ERROR");
    }

    @Test
    void reportsAnUnknownPathAndAnUnsupportedMethod() throws Exception {
        expectError(mvc.perform(get("/api/nothing")), 404, "NOT_FOUND");
        expectError(mvc.perform(post("/api/periods")), 405, "METHOD_NOT_ALLOWED");
    }

    private static ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.timestamp").isString());
    }
}

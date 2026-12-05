package it.unict.isd.solar.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auth0.jwt.JWT;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.jayway.jsonpath.JsonPath;
import it.unict.isd.solar.importer.CsvImporter;
import it.unict.isd.solar.repository.ReadingRepository;
import it.unict.isd.solar.service.AnalysisService;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Login, token and permissions through the whole server, with the demo users of the test configuration:
 * user/user-pass, analyst/analyst-pass, admin/admin-pass.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SecurityProperties properties;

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
        analyses.computeAll();
    }

    // ---------------------------------------------------------------- login

    @Test
    void logsInAndReceivesASignedTokenWithRoleAndPermissions() throws Exception {
        String body = login("analyst", "analyst-pass")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.username").value("analyst"))
                .andExpect(jsonPath("$.role").value("ANALYST"))
                .andExpect(jsonPath("$.permissions",
                        contains("READ_AGGREGATES", "READ_WEATHER_ANALYSIS", "READ_READINGS", "VERIFY_ANCHORS")))
                .andExpect(jsonPath("$.expiresAt").isString())
                .andReturn().getResponse().getContentAsString();

        DecodedJWT jwt = JWT.decode(JsonPath.read(body, "$.token"));
        assertThat(jwt.getIssuer()).isEqualTo("solar-server");
        assertThat(jwt.getSubject()).isEqualTo("analyst");
        assertThat(jwt.getClaim("role").asString()).isEqualTo("ANALYST");
        assertThat(Duration.between(jwt.getIssuedAtAsInstant(), jwt.getExpiresAtAsInstant()))
                .isEqualTo(Duration.ofHours(1));
        assertThat(jwt.getId()).isNotBlank();
    }

    @Test
    void theTokenOfTheLoginOpensTheProtectedEndpoints() throws Exception {
        String token = tokenOf("user", "user-pass");

        mvc.perform(get("/api/periods").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periods[0].id").value("all"));
    }

    @Test
    void rejectsAWrongPasswordAndAnUnknownUserWithTheSameAnswer() throws Exception {
        expectUnauthorized(login("admin", "wrong"), "Invalid username or password");
        expectUnauthorized(login("nobody", "admin-pass"), "Invalid username or password");
    }

    @Test
    void rejectsAnIncompleteOrMalformedLogin() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("Field 'password' must not be blank"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{username"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.TEXT_PLAIN).content("admin"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    // ---------------------------------------------------------------- 401

    @Test
    void refusesARequestWithoutToken() throws Exception {
        expectUnauthorized(mvc.perform(get("/api/periods")), "Missing bearer token");
        expectUnauthorized(mvc.perform(get("/api/periods").header(HttpHeaders.AUTHORIZATION, "Basic YWRtaW4=")),
                "Missing bearer token");
    }

    @Test
    void refusesAnExpiredToken() throws Exception {
        TokenService yesterday = new TokenService(properties,
                Clock.fixed(Instant.now().minus(Duration.ofDays(1)), ZoneOffset.UTC));
        String expired = yesterday.issue("admin", Role.ADMIN).token();

        expectUnauthorized(withToken("/api/periods", expired), "Token expired");
    }

    @Test
    void refusesATamperedToken() throws Exception {
        String token = tokenOf("user", "user-pass");
        String[] parts = token.split("\\.");
        String tampered = parts[0] + "." + parts[1] + "." + new StringBuilder(parts[2]).reverse();

        expectUnauthorized(withToken("/api/periods", tampered), "Invalid token");
        expectUnauthorized(withToken("/api/periods", "not-a-token"), "Invalid token");
    }

    // ---------------------------------------------------------------- 403

    @ParameterizedTest(name = "{0} on {1} -> {2}")
    @CsvSource({
        "user,    /api/periods/2017/production,       200",
        "user,    /api/periods/2017/rankings,         200",
        "user,    /api/periods/2017/weather,          403",
        "user,    /api/readings?date=2017-06-01,      403",
        "analyst, /api/periods/2017/production,       200",
        "analyst, /api/periods/2017/weather,          200",
        "analyst, /api/readings?date=2017-06-01,      200",
        "admin,   /api/periods/2017/weather,          200",
        "admin,   /api/readings?date=2017-06-01,      200",
    })
    void grantsEachRoleOnlyItsPermissions(String username, String path, int expectedStatus) throws Exception {
        String token = tokenOf(username, username + "-pass");

        withToken(path, token).andExpect(status().is(expectedStatus));
    }

    @Test
    void explainsWhichPermissionIsMissing() throws Exception {
        withToken("/api/readings?date=2017-06-01", tokenOf("user", "user-pass"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Permission READ_READINGS required"));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions login(String username, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"));
    }

    private String tokenOf(String username, String password) throws Exception {
        String body = login(username, password).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private ResultActions withToken(String path, String token) throws Exception {
        return mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private static void expectUnauthorized(ResultActions result, String message) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value(message));
    }
}

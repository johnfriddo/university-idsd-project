package it.unict.isd.solar.api;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.unict.isd.solar.facade.SolarFacade;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The controller alone, with a mock facade: it only translates HTTP into facade calls. */
@WebMvcTest(PeriodController.class)
class PeriodControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private SolarFacade facade;

    @Test
    void passesThePeriodAndTheDefaultLimitToTheFacade() throws Exception {
        mvc.perform(get("/api/periods/2019/rankings")).andExpect(status().isOk());

        verify(facade).getRankings("2019", 10);
    }

    @Test
    void passesTheRequestedLimitToTheFacade() throws Exception {
        mvc.perform(get("/api/periods/2019-06/rankings").param("limit", "25")).andExpect(status().isOk());

        verify(facade).getRankings("2019-06", 25);
    }

    @Test
    void hidesTheDetailsOfAnUnexpectedError() throws Exception {
        when(facade.getPeriods()).thenThrow(new IllegalStateException("connection to jdbc:h2:secret failed"));

        mvc.perform(get("/api/periods"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value("Unexpected error"))
                .andExpect(content().string(not(containsString("secret"))));
    }
}

package it.unict.isd.solar.api;

import it.unict.isd.solar.dto.ReadingDto;
import it.unict.isd.solar.dto.ReportDto;
import it.unict.isd.solar.facade.SolarFacade;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The REST API. Each method maps an HTTP request to one call of the Remote Facade and contains no logic, so the
 * same facade could be exposed with another protocol (the slides use RMI).
 *
 * <p>Errors are answered in the standard ProblemDetail format by Spring: 400 malformed request, 404 not found.
 */
@RestController
@RequestMapping("/api")
public class SolarController {

    private final SolarFacade facade;

    public SolarController(SolarFacade facade) {
        this.facade = facade;
    }

    @GetMapping("/periods")
    public List<String> periods() {
        return facade.periods();
    }

    @GetMapping("/reports/{period}")
    public ReportDto report(@PathVariable String period) {
        return facade.report(period);
    }

    @GetMapping("/reports/{period}/weather")
    public Map<String, Double> weather(@PathVariable String period) {
        return facade.weather(period);
    }

    @GetMapping("/readings")
    public List<ReadingDto> readings(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        return facade.readingsOf(day);
    }
}

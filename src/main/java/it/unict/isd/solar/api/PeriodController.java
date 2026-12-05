package it.unict.isd.solar.api;

import it.unict.isd.solar.dto.PeriodsDto;
import it.unict.isd.solar.dto.ProductionReportDto;
import it.unict.isd.solar.dto.RankingsDto;
import it.unict.isd.solar.dto.WeatherReportDto;
import it.unict.isd.solar.facade.SolarFacade;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints of the analyses of a period. Thin: it reads the HTTP parameters, validates their format and
 * calls the Remote Facade.
 */
@RestController
@RequestMapping("/api/periods")
public class PeriodController {

    private final SolarFacade facade;

    public PeriodController(SolarFacade facade) {
        this.facade = facade;
    }

    @GetMapping
    public PeriodsDto periods() {
        return facade.getPeriods();
    }

    @GetMapping("/{period}/production")
    public ProductionReportDto production(@PathVariable String period) {
        return facade.getProductionReport(period);
    }

    @GetMapping("/{period}/rankings")
    public RankingsDto rankings(@PathVariable String period,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit) {
        return facade.getRankings(period, limit);
    }

    @GetMapping("/{period}/weather")
    public WeatherReportDto weather(@PathVariable String period) {
        return facade.getWeatherReport(period);
    }
}

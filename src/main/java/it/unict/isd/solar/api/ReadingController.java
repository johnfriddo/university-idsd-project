package it.unict.isd.solar.api;

import it.unict.isd.solar.dto.DayReadingsDto;
import it.unict.isd.solar.facade.SolarFacade;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints of the single readings. Insertion and correction arrive in phase 8. */
@RestController
@RequestMapping("/api/readings")
public class ReadingController {

    private final SolarFacade facade;

    public ReadingController(SolarFacade facade) {
        this.facade = facade;
    }

    /** The readings of a day, given as {@code 2019-06-15}. */
    @GetMapping
    public DayReadingsDto readings(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return facade.getDayReadings(date);
    }
}

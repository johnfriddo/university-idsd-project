package it.unict.isd.solar.api;

import it.unict.isd.solar.dto.CorrectReadingRequest;
import it.unict.isd.solar.dto.CreateReadingRequest;
import it.unict.isd.solar.dto.DayReadingsDto;
import it.unict.isd.solar.dto.ReadingHistoryDto;
import it.unict.isd.solar.dto.UndoRequest;
import it.unict.isd.solar.dto.WriteResultDto;
import it.unict.isd.solar.facade.SolarFacade;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints of the single readings: reading, correction history, insertion, correction and undo. */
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

    @GetMapping("/{id}/history")
    public ReadingHistoryDto history(@PathVariable long id) {
        return facade.getReadingHistory(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WriteResultDto create(@Valid @RequestBody CreateReadingRequest request) {
        return facade.createReading(request);
    }

    @PutMapping("/{id}")
    public WriteResultDto correct(@PathVariable long id, @Valid @RequestBody CorrectReadingRequest request) {
        return facade.correctReading(id, request);
    }

    @PostMapping("/{id}/undo")
    public WriteResultDto undo(@PathVariable long id, @Valid @RequestBody UndoRequest request) {
        return facade.undoCorrection(id, request);
    }
}

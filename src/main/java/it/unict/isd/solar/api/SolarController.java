package it.unict.isd.solar.api;

import it.unict.isd.solar.dto.ReadingDto;
import it.unict.isd.solar.dto.ReportDto;
import it.unict.isd.solar.dto.SuggestionRequest;
import it.unict.isd.solar.dto.SuggestionResponse;
import it.unict.isd.solar.dto.VerificationDto;
import it.unict.isd.solar.facade.SolarFacade;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The REST API. Each method maps an HTTP request to one call of the Remote Facade and contains no logic, so the
 * same facade could be exposed with another protocol (the slides use RMI).
 *
 * <p>Every endpoint except the login requires {@code Authorization: Bearer <token>}. Errors are answered in the
 * standard ProblemDetail format by Spring: 400 malformed request, 401 not authenticated, 403 role not allowed,
 * 404 not found, 409 conflict, 503 blockchain unavailable. Writes require an {@code Idempotency-Key} header.
 */
@RestController
@RequestMapping("/api")
public class SolarController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final SolarFacade facade;

    public SolarController(SolarFacade facade) {
        this.facade = facade;
    }

    /** Login with {@code Authorization: Basic base64(username:password)}; the answer is the token. */
    @PostMapping(path = "/auth/login", produces = MediaType.TEXT_PLAIN_VALUE)
    public String login(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return facade.login(authorization);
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

    @PostMapping("/batch")
    public List<SuggestionResponse> batch(@RequestBody List<SuggestionRequest> requests) {
        return facade.batch(requests);
    }

    @GetMapping("/readings")
    public List<ReadingDto> readings(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        return facade.readingsOf(day);
    }

    @GetMapping("/readings/{id}/history")
    public List<ReadingDto> history(@PathVariable long id) {
        return facade.history(id);
    }

    @PostMapping("/readings")
    @ResponseStatus(HttpStatus.CREATED)
    public ReadingDto create(@RequestHeader(name = IDEMPOTENCY_KEY, required = false) String requestId,
            @Valid @RequestBody ReadingDto reading) {
        return facade.create(requestId, reading);
    }

    @PutMapping("/readings/{id}")
    public ReadingDto correct(@RequestHeader(name = IDEMPOTENCY_KEY, required = false) String requestId,
            @PathVariable long id, @Valid @RequestBody ReadingDto values) {
        return facade.correct(requestId, id, values);
    }

    @PostMapping("/readings/{id}/undo")
    public ReadingDto undo(@RequestHeader(name = IDEMPOTENCY_KEY, required = false) String requestId,
            @PathVariable long id) {
        return facade.undo(requestId, id);
    }

    @GetMapping("/anchors/{day}")
    public VerificationDto verify(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        return facade.verify(day);
    }
}

package it.unict.isd.solar.facade;

import com.auth0.jwt.interfaces.DecodedJWT;
import it.unict.isd.solar.domain.Analysis;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.domain.ReadingMemento;
import it.unict.isd.solar.dto.ReadingDto;
import it.unict.isd.solar.dto.ReportDto;
import it.unict.isd.solar.dto.SuggestionRequest;
import it.unict.isd.solar.dto.SuggestionResponse;
import it.unict.isd.solar.dto.VerificationDto;
import it.unict.isd.solar.security.AuthService;
import it.unict.isd.solar.security.RequiresRole;
import it.unict.isd.solar.security.Role;
import it.unict.isd.solar.service.AnalysisService;
import it.unict.isd.solar.service.AnchorService;
import it.unict.isd.solar.service.ReadingService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Remote Facade (slide L5_RemoteFacadeDTO): the coarse-grained interface the client calls through the REST
 * controller. One call gives everything a screen needs (for instance all the analyses of a period in one
 * {@link ReportDto}), so the client makes few calls over the network.
 *
 * <ul>
 *   <li>It contains no domain logic: it delegates to the services and translates between domain objects and DTOs,
 *       playing the role of the Assembler.</li>
 *   <li>Every method except the login carries its authorization rule ({@link RequiresRole}), checked by the
 *       Reference Monitor aspect before the method runs.</li>
 *   <li>It is also the BatchProcessor of the Request Batch (slide L11): {@link #batch} runs each request of the batch
 *       by calling the facade again through its Spring proxy ({@code self}), so the Reference Monitor checks every
 *       single request, and the failure of one request does not stop the others.</li>
 * </ul>
 */
@Component
public class SolarFacade {

    /** Requests accepted in one batch. */
    public static final int MAX_BATCH_SIZE = 20;
    private static final String BASIC = "Basic ";

    private final AuthService auth;
    private final AnalysisService analyses;
    private final ReadingService readings;
    private final AnchorService anchors;
    private final SolarFacade self;

    public SolarFacade(AuthService auth, AnalysisService analyses, ReadingService readings, AnchorService anchors,
            @Lazy SolarFacade self) {
        this.auth = auth;
        this.analyses = analyses;
        this.readings = readings;
        this.anchors = anchors;
        this.self = self;
    }

    // ---------------------------------------------------------------- login

    /**
     * Checks the credentials sent with HTTP Basic ({@code Authorization: Basic base64(username:password)}) and returns
     * the signed token. The client reads its name and role inside the token.
     */
    public String login(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, BASIC, 0, BASIC.length())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing credentials");
        }
        String credentials;
        try {
            credentials = new String(Base64.getDecoder().decode(authorization.substring(BASIC.length()).trim()),
                    StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Malformed credentials", e);
        }
        int colon = credentials.indexOf(':');
        if (colon < 0) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Malformed credentials");
        }
        return auth.login(credentials.substring(0, colon), credentials.substring(colon + 1));
    }

    // ---------------------------------------------------------------- analyses

    @RequiresRole(Role.USER)
    public List<String> periods() {
        return analyses.periods();
    }

    @RequiresRole(Role.USER)
    public ReportDto report(String period) {
        Analysis a = analyses.analysis(period);
        return new ReportDto(a.period(), a.firstDay(), a.lastDay(), a.totalWh(), a.daysWithData(),
                a.dailyAverageWh(), a.hourlyAverageWh(), a.dailyWh(), a.monthlyTotalWh(), a.monthlyDailyAverageWh(),
                a.topProductionDays(), a.topProductionHours(), a.topRadiationDays(), a.topRadiationHours(),
                a.bestMonth(), a.bestMonthWh(), a.previousYearWh());
    }

    /** Average production of a daytime reading for each weather condition, 1 (clear) to 5 (precipitation). */
    @RequiresRole(Role.ANALYST)
    public Map<String, Double> weather(String period) {
        return analyses.analysis(period).weatherAverageWh();
    }

    // ---------------------------------------------------------------- suggestions (Request Batch)

    /**
     * Runs the requests of a batch, in order, and returns one response per request.
     *
     * @throws ResponseStatusException 400 if the batch is empty, longer than {@link #MAX_BATCH_SIZE}, or has missing
     *                                 or repeated request ids
     */
    @RequiresRole(Role.USER)
    public List<SuggestionResponse> batch(List<SuggestionRequest> requests) {
        if (requests == null || requests.isEmpty() || requests.size() > MAX_BATCH_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A batch holds 1 to " + MAX_BATCH_SIZE + " requests");
        }
        Set<String> ids = new HashSet<>();
        for (SuggestionRequest request : requests) {
            if (request == null || request.requestId() == null || request.requestId().isBlank()
                    || !ids.add(request.requestId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Every request needs its own requestId");
            }
        }
        List<SuggestionResponse> responses = new ArrayList<>(requests.size());
        for (SuggestionRequest request : requests) {
            try {
                responses.add(new SuggestionResponse(request.requestId(), 200, suggestion(request), null));
            } catch (ResponseStatusException e) {
                responses.add(new SuggestionResponse(request.requestId(), e.getStatusCode().value(), null,
                        e.getReason()));
            }
        }
        return responses;
    }

    private Map<String, Double> suggestion(SuggestionRequest request) {
        Map<String, String> params = request.params() == null ? Map.of() : request.params();
        String type = request.type() == null ? "" : request.type();
        return switch (type) {
            case "BEST_DAYS" -> self.bestDays(params.get("period"), limit(params.get("limit")));
            case "BEST_MONTH" -> self.bestMonth(params.get("period"));
            case "MONTH_VS_PREVIOUS_YEAR" -> self.monthComparison(params.get("month"));
            case "BEST_WEATHER" -> self.bestWeather(params.get("period"));
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown suggestion type: " + type);
        };
    }

    private static int limit(String value) {
        if (value == null || value.isBlank()) {
            return 5;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The limit is not an integer: " + value);
        }
    }

    @RequiresRole(Role.USER)
    public Map<String, Double> bestDays(String period, int limit) {
        return analyses.bestDays(period, limit);
    }

    @RequiresRole(Role.USER)
    public Map<String, Double> bestMonth(String period) {
        return analyses.bestMonth(period);
    }

    @RequiresRole(Role.USER)
    public Map<String, Double> monthComparison(String month) {
        return analyses.monthComparison(month);
    }

    @RequiresRole(Role.ANALYST)
    public Map<String, Double> bestWeather(String period) {
        return analyses.bestWeather(period);
    }

    // ---------------------------------------------------------------- readings

    @RequiresRole(Role.ANALYST)
    public List<ReadingDto> readingsOf(LocalDate day) {
        return readings.readingsOf(day).stream().map(SolarFacade::toDto).toList();
    }

    /** The reading as it is now, followed by its states before each correction in force, newest first. */
    @RequiresRole(Role.ANALYST)
    public List<ReadingDto> history(long id) {
        Reading current = readings.find(id);
        List<ReadingDto> states = new ArrayList<>();
        states.add(toDto(current));
        for (ReadingMemento memento : readings.history(id)) {
            states.add(new ReadingDto(id, current.getTime(), memento.energyWh(), memento.ghi(), memento.temperature(),
                    memento.sun(), memento.weatherType(), memento.revision(), memento.changedBy(),
                    memento.changedAt()));
        }
        return states;
    }

    @RequiresRole(Role.ADMIN)
    public ReadingDto create(String requestId, ReadingDto reading) {
        if (reading.time() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The time of the new reading is missing");
        }
        return toDto(readings.create(currentUser(), requestId, fromDto(reading)));
    }

    @RequiresRole(Role.ADMIN)
    public ReadingDto correct(String requestId, long id, ReadingDto values) {
        return toDto(readings.correct(currentUser(), requestId, id, fromDto(values)));
    }

    @RequiresRole(Role.ADMIN)
    public ReadingDto undo(String requestId, long id) {
        return toDto(readings.undo(currentUser(), requestId, id));
    }

    // ---------------------------------------------------------------- blockchain

    @RequiresRole(Role.ANALYST)
    public VerificationDto verify(LocalDate day) {
        return anchors.verify(day);
    }

    // ---------------------------------------------------------------- Assembler

    private String currentUser() {
        DecodedJWT session = auth.currentSession();
        return session.getSubject();
    }

    private static ReadingDto toDto(Reading reading) {
        return new ReadingDto(reading.getId(), reading.getTime(), reading.getEnergyWh(), reading.getGhi(),
                reading.getTemperature(), reading.isSun(), reading.getWeatherType(), reading.getRevision(), null, null);
    }

    private static Reading fromDto(ReadingDto dto) {
        // the time of a correction is not used: a placeholder keeps the domain object complete
        return new Reading(null, dto.time() == null ? LocalDate.EPOCH.atStartOfDay() : dto.time(), dto.energyWh(),
                dto.ghi(), dto.temperature(), dto.sun(), dto.weatherType(), 0);
    }
}

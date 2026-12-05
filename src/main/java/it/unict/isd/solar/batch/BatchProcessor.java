package it.unict.isd.solar.batch;

import it.unict.isd.solar.dto.BatchRequestDto;
import it.unict.isd.solar.dto.BatchResponseDto;
import it.unict.isd.solar.dto.ErrorDto;
import it.unict.isd.solar.dto.SuggestionRequest;
import it.unict.isd.solar.dto.SuggestionResponse;
import it.unict.isd.solar.facade.ErrorTranslator;
import it.unict.isd.solar.facade.SolarFacade;
import it.unict.isd.solar.security.SessionContext;
import it.unict.isd.solar.service.InvalidRequestException;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Batch Processor of the Request Batch pattern (slide L11_RequestBatch): the server side that receives a batch,
 * splits it into its requests, processes each one and returns the responses together, in the same order.
 *
 * <ul>
 *   <li><b>One call per request.</b> Each request becomes one call to a method of the Remote Facade. The
 *       processor is a separate object, as in the slide, so these calls go through the facade's proxy and the
 *       Reference Monitor checks the permission of every single request.</li>
 *   <li><b>A failure stays in its response.</b> An error (invalid parameters, no data, permission missing) is
 *       written in the response of that request only; the other requests are answered as usual. This avoids the
 *       risk listed among the trade-offs of the pattern, the failure of the whole batch because of one request.
 *       The batch is refused as a whole only when two requests share an id.</li>
 *   <li><b>In parallel.</b> The requests run at the same time with {@link CompletableFuture} (slide
 *       L11_JavaCompletable): {@code supplyAsync} starts each one, {@code completeOnTimeout} gives an error
 *       response to a request that takes too long, {@code allOf(...).join()} waits for all of them. Each worker
 *       thread runs with the session of the caller.</li>
 * </ul>
 */
@Component
public class BatchProcessor {

    static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);
    static final int DEFAULT_BEST_DAYS = 10;
    static final String TIMEOUT = "TIMEOUT";

    private static final Logger log = LoggerFactory.getLogger(BatchProcessor.class);

    private final SolarFacade facade;
    private final SessionContext sessions;
    private final ExecutorService executor;
    private final Duration requestTimeout;

    @Autowired
    public BatchProcessor(SolarFacade facade, SessionContext sessions,
            @Qualifier("batchExecutor") ExecutorService executor) {
        this(facade, sessions, executor, REQUEST_TIMEOUT);
    }

    /** With a given time limit per request, so that tests need not wait for the real one. */
    BatchProcessor(SolarFacade facade, SessionContext sessions, ExecutorService executor, Duration requestTimeout) {
        this.facade = facade;
        this.sessions = sessions;
        this.executor = executor;
        this.requestTimeout = requestTimeout;
    }

    /**
     * Processes all the requests of a batch.
     *
     * @throws InvalidBatchException if the batch is empty or two requests have the same id
     */
    public BatchResponseDto process(BatchRequestDto batch) {
        List<SuggestionRequest> requests = batch.requests();
        requireDistinctIds(requests);
        List<CompletableFuture<SuggestionResponse>> responses = requests.stream()
                .map(request -> CompletableFuture
                        .supplyAsync(sessions.withCurrentSession(() -> processRequest(request)), executor)
                        .completeOnTimeout(timedOut(request), requestTimeout.toMillis(), TimeUnit.MILLISECONDS))
                .toList();
        CompletableFuture.allOf(responses.toArray(CompletableFuture[]::new)).join();
        return new BatchResponseDto(responses.stream().map(CompletableFuture::join).toList());
    }

    /** One request: the result, or the error that stopped it, never an exception. */
    SuggestionResponse processRequest(SuggestionRequest request) {
        try {
            return SuggestionResponse.ok(request.requestId(), execute(request));
        } catch (RuntimeException e) {
            if (!ErrorTranslator.isKnown(e)) {
                log.error("Unexpected error in batch request {}", request.requestId(), e);
            }
            return SuggestionResponse.error(request.requestId(), ErrorTranslator.toErrorDto(e));
        }
    }

    private Object execute(SuggestionRequest request) {
        SuggestionParameters params = new SuggestionParameters(request.params());
        return switch (typeOf(request)) {
            case BEST_DAYS -> facade.bestDays(params.text("period"), params.integer("limit", DEFAULT_BEST_DAYS));
            case BEST_MONTH -> facade.bestMonth(params.text("period"));
            case MONTH_VS_PREVIOUS_YEAR -> facade.monthVsPreviousYear(params.month("month"));
            case BEST_WEATHER -> facade.bestWeather(params.text("period"));
        };
    }

    private static SuggestionType typeOf(SuggestionRequest request) {
        try {
            return SuggestionType.valueOf(request.type().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvalidRequestException("Unknown suggestion type '" + request.type() + "'");
        }
    }

    private SuggestionResponse timedOut(SuggestionRequest request) {
        ErrorDto error = ErrorTranslator.error(504, TIMEOUT,
                "No answer within " + requestTimeout.toMillis() + " ms");
        return SuggestionResponse.error(request.requestId(), error);
    }

    private static void requireDistinctIds(List<SuggestionRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            throw new InvalidBatchException("The batch contains no requests");
        }
        Set<String> ids = new HashSet<>();
        for (SuggestionRequest request : requests) {
            if (!ids.add(request.requestId())) {
                throw new InvalidBatchException("Duplicate requestId '" + request.requestId() + "'");
            }
        }
    }
}

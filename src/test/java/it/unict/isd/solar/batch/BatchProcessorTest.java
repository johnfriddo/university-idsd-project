package it.unict.isd.solar.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import it.unict.isd.solar.dto.BatchRequestDto;
import it.unict.isd.solar.dto.BatchResponseDto;
import it.unict.isd.solar.dto.MonthlyProductionDto;
import it.unict.isd.solar.dto.SuggestionRequest;
import it.unict.isd.solar.dto.SuggestionResponse;
import it.unict.isd.solar.facade.SolarFacade;
import it.unict.isd.solar.security.SessionContext;
import java.time.Duration;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The processor alone, with a mock facade, to check parallelism, time limits and error isolation. */
class BatchProcessorTest {

    private final SolarFacade facade = mock(SolarFacade.class);
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
    private final BatchProcessor processor =
            new BatchProcessor(facade, new SessionContext(), executor, Duration.ofMillis(500));

    @AfterEach
    void stopThreads() {
        executor.shutdownNow();
    }

    @Test
    void runsTheRequestsInParallel() {
        // each call waits until both have started: run one after the other, they would wait forever
        CountDownLatch bothStarted = new CountDownLatch(2);
        when(facade.bestMonth("2018")).thenAnswer(call -> meet(bothStarted, month("2018-05")));
        when(facade.bestMonth("2019")).thenAnswer(call -> meet(bothStarted, month("2019-06")));

        BatchResponseDto result = processor.process(batch(
                request("a", "BEST_MONTH", Map.of("period", "2018")),
                request("b", "BEST_MONTH", Map.of("period", "2019"))));

        assertThat(result.responses()).extracting(SuggestionResponse::status).containsExactly("OK", "OK");
    }

    @Test
    void keepsTheOrderOfTheRequests() {
        when(facade.bestMonth("2018")).thenAnswer(call -> {
            Thread.sleep(100); // the first request finishes last
            return month("2018-05");
        });
        when(facade.bestMonth("2019")).thenReturn(month("2019-06"));

        BatchResponseDto result = processor.process(batch(
                request("first", "BEST_MONTH", Map.of("period", "2018")),
                request("second", "BEST_MONTH", Map.of("period", "2019"))));

        assertThat(result.responses()).extracting(SuggestionResponse::requestId).containsExactly("first", "second");
        assertThat(result.responses().getFirst().result()).isEqualTo(month("2018-05"));
    }

    @Test
    void answersARequestThatTakesTooLongWithATimeout() {
        when(facade.bestMonth("2018")).thenAnswer(call -> {
            Thread.sleep(5_000);
            return month("2018-05");
        });
        when(facade.bestMonth("2019")).thenReturn(month("2019-06"));

        BatchResponseDto result = processor.process(batch(
                request("slow", "BEST_MONTH", Map.of("period", "2018")),
                request("fast", "BEST_MONTH", Map.of("period", "2019"))));

        SuggestionResponse slow = result.responses().get(0);
        assertThat(slow.status()).isEqualTo("ERROR");
        assertThat(slow.error().status()).isEqualTo(504);
        assertThat(slow.error().code()).isEqualTo("TIMEOUT");
        assertThat(result.responses().get(1).status()).isEqualTo("OK");
    }

    @Test
    void hidesTheDetailsOfAnUnexpectedErrorAndAnswersTheOtherRequests() {
        when(facade.bestMonth("2018")).thenThrow(new IllegalStateException("jdbc:h2:secret is down"));
        when(facade.monthVsPreviousYear(YearMonth.of(2019, 6))).thenReturn(null);

        BatchResponseDto result = processor.process(batch(
                request("broken", "BEST_MONTH", Map.of("period", "2018")),
                request("fine", "MONTH_VS_PREVIOUS_YEAR", Map.of("month", "2019-06"))));

        SuggestionResponse broken = result.responses().get(0);
        assertThat(broken.error().status()).isEqualTo(500);
        assertThat(broken.error().code()).isEqualTo("INTERNAL_ERROR");
        assertThat(broken.error().message()).isEqualTo("Unexpected error");
        assertThat(result.responses().get(1).status()).isEqualTo("OK");
    }

    @Test
    void refusesTheWholeBatchWhenTwoRequestsShareAnId() {
        BatchRequestDto duplicated = batch(
                request("same", "BEST_MONTH", Map.of("period", "2018")),
                request("same", "BEST_MONTH", Map.of("period", "2019")));

        assertThatThrownBy(() -> processor.process(duplicated))
                .isInstanceOf(InvalidBatchException.class)
                .hasMessage("Duplicate requestId 'same'");
        verifyNoInteractions(facade);
    }

    @Test
    void acceptsTheTypeInAnyCase() {
        when(facade.bestMonth("2018")).thenReturn(month("2018-05"));

        BatchResponseDto result = processor.process(batch(request("a", " best_month ", Map.of("period", "2018"))));

        assertThat(result.responses().getFirst().status()).isEqualTo("OK");
    }

    private static MonthlyProductionDto meet(CountDownLatch latch, MonthlyProductionDto result)
            throws InterruptedException {
        latch.countDown();
        if (!latch.await(2, TimeUnit.SECONDS)) {
            throw new IllegalStateException("the other request never started");
        }
        return result;
    }

    private static MonthlyProductionDto month(String month) {
        return new MonthlyProductionDto(YearMonth.parse(month), 1000, 100.0, 10);
    }

    private static SuggestionRequest request(String id, String type, Map<String, String> params) {
        return new SuggestionRequest(id, type, params);
    }

    private static BatchRequestDto batch(SuggestionRequest... requests) {
        return new BatchRequestDto(List.of(requests));
    }
}

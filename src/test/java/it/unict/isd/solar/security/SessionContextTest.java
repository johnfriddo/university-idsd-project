package it.unict.isd.solar.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class SessionContextTest {

    private final SessionContext sessions = new SessionContext();
    private final Session analyst = new Session("analyst", Role.ANALYST, "id", Instant.now().plusSeconds(60));

    @Test
    void anotherThreadHasNoSessionOfItsOwn() throws Exception {
        sessions.set(analyst);
        try (ExecutorService worker = Executors.newSingleThreadExecutor()) {
            assertThat(worker.submit(sessions::current).get()).isEmpty();
        } finally {
            sessions.clear();
        }
    }

    @Test
    void passesTheSessionOfTheCallerToAnotherThreadAndRemovesItAfterwards() throws Exception {
        sessions.set(analyst);
        try (ExecutorService worker = Executors.newSingleThreadExecutor()) {
            Optional<Session> seen = CompletableFuture
                    .supplyAsync(sessions.withCurrentSession(sessions::current), worker).get();
            Optional<Session> afterwards = worker.submit(sessions::current).get();

            assertThat(seen).contains(analyst);
            assertThat(afterwards).isEmpty();
        } finally {
            sessions.clear();
        }
    }
}

package it.unict.isd.solar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import it.unict.isd.solar.domain.ProcessedMessage;
import it.unict.isd.solar.repository.ProcessedMessageRepository;
import it.unict.isd.solar.repository.UserRepository;
import it.unict.isd.solar.security.Role;
import it.unict.isd.solar.security.User;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class IdempotentReceiverTest {

    @Autowired
    private IdempotentReceiver receiver;

    @Autowired
    private ProcessedMessageRepository messages;

    @Autowired
    private UserRepository users;

    private final AtomicInteger runs = new AtomicInteger();

    @Test
    void aRepeatedRequestGetsTheSavedResponseWithoutBeingProcessedAgain() {
        UUID id = UUID.randomUUID();

        String first = receiver.execute("admin", id, "op", "body", String.class, this::process);
        String second = receiver.execute("admin", id, "op", "body", String.class, this::process);

        assertThat(first).isEqualTo("response 1");
        assertThat(second).isEqualTo("response 1");
        assertThat(runs).hasValue(1);
    }

    @Test
    void theSameIdFromTwoUsersIsTwoRequests() {
        UUID id = UUID.randomUUID();

        receiver.execute("admin", id, "op", "body", String.class, this::process);
        receiver.execute("other-admin", id, "op", "body", String.class, this::process);

        assertThat(runs).hasValue(2);
    }

    @Test
    void refusesAnIdReusedForADifferentRequest() {
        UUID id = UUID.randomUUID();
        receiver.execute("admin", id, "correctReading 1", "body", String.class, this::process);

        assertThatThrownBy(() -> receiver.execute("admin", id, "correctReading 1", "other body", String.class,
                this::process))
                .isInstanceOf(ConflictException.class)
                .hasMessage("requestId " + id + " was already used for a different request");
        assertThatThrownBy(() -> receiver.execute("admin", id, "correctReading 2", "body", String.class,
                this::process))
                .isInstanceOf(ConflictException.class);
        assertThat(runs).hasValue(1);
    }

    @Test
    void aFailedRequestIsNotSavedAndCanBeSentAgain() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> receiver.execute("admin", id, "op", "body", String.class, () -> {
            runs.incrementAndGet();
            throw new ConflictException("not now");
        })).isInstanceOf(ConflictException.class);
        String retried = receiver.execute("admin", id, "op", "body", String.class, this::process);

        assertThat(retried).isEqualTo("response 2");
        assertThat(messages.findByUsernameAndRequestId("admin", id)).isPresent();
    }

    @Test
    void twoCopiesArrivingAtTheSameMomentAreAppliedOnce() throws Exception {
        UUID id = UUID.randomUUID();
        String prefix = "copy-" + id + "-";
        AtomicReference<Supplier<String>> processing = new AtomicReference<>();
        try (ExecutorService otherClient = Executors.newSingleThreadExecutor()) {
            processing.set(() -> {
                int run = runs.incrementAndGet();
                users.save(new User(prefix + run, "hash", Role.USER)); // the effect of the request
                if (run == 1) {
                    // the first copy is still in its transaction when the second copy arrives and completes
                    try {
                        otherClient.submit(() -> receiver.execute("admin", id, "op", "body", String.class,
                                processing.get())).get();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
                return "response " + run;
            });

            String first = receiver.execute("admin", id, "op", "body", String.class, processing.get());

            assertThat(runs).hasValue(2);
            assertThat(first).isEqualTo("response 2");
            assertThat(users.findAll()).extracting(User::getUsername)
                    .filteredOn(name -> name.startsWith(prefix))
                    .containsExactly(prefix + 2);
        }
    }

    @Test
    void forgetsTheMessagesOlderThanOneDay() {
        UUID old = UUID.randomUUID();
        UUID recent = UUID.randomUUID();
        Instant now = Instant.now();
        messages.save(new ProcessedMessage("admin", old, "f", now.minus(Duration.ofHours(25)), "\"x\""));
        messages.save(new ProcessedMessage("admin", recent, "f", now.minus(Duration.ofHours(23)), "\"x\""));

        assertThat(receiver.purgeExpired()).isPositive();

        assertThat(messages.findByUsernameAndRequestId("admin", old)).isEmpty();
        assertThat(messages.findByUsernameAndRequestId("admin", recent)).isPresent();
    }

    private String process() {
        return "response " + runs.incrementAndGet();
    }
}

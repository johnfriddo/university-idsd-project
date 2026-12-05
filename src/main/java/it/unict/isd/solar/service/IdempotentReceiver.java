package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.ProcessedMessage;
import it.unict.isd.solar.repository.ProcessedMessageRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Message Receiver of the Idempotent Receiver pattern (slide L11): a write request processed many times has the
 * same effect as processed once.
 *
 * <p>The client gives each write a unique id. Before processing, the receiver looks for (user, id) among the
 * messages already processed (the MessageDB, here the {@code processed_message} table):
 * <ul>
 *   <li>if found, it returns the response saved then, without applying the change again;</li>
 *   <li>otherwise it processes the request and saves the response, in the same transaction as the change: either
 *       both are stored or neither.</li>
 * </ul>
 *
 * <p>Two further cases are handled. An id reused for a different request is refused (409), because answering with
 * the response of another request would mislead the client. Two copies of the same request that arrive at the
 * same moment both miss the lookup: the database keeps only one message per (user, id), so the second commit
 * fails, its change is rolled back, and it answers with the response of the first. Saved messages are deleted
 * after a retention time (24 hours), as the slide suggests.
 */
@Component
public class IdempotentReceiver {

    private static final Logger log = LoggerFactory.getLogger(IdempotentReceiver.class);

    private final ProcessedMessageRepository messages;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    private final Duration retention;

    public IdempotentReceiver(ProcessedMessageRepository messages, PlatformTransactionManager transactionManager,
            ObjectMapper json, @Value("${solar.idempotency.retention:24h}") Duration retention) {
        this.messages = messages;
        this.transactions = new TransactionTemplate(transactionManager);
        this.json = json;
        this.retention = retention;
    }

    /**
     * Processes a write once per (user, request id).
     *
     * @param username     who sends the request
     * @param requestId    the id chosen by the client
     * @param operation    what the request does and on what, e.g. {@code correctReading 42}
     * @param request      the request body, to recognise an id reused for a different request
     * @param responseType the type of the response, to read a saved response back
     * @param processing   the write itself; it runs in a transaction together with the saving of its response
     * @throws ConflictException if the id was already used by this user for a different request
     */
    public <T> T execute(String username, UUID requestId, String operation, Object request, Class<T> responseType,
            Supplier<T> processing) {
        String fingerprint = fingerprint(operation, request);
        Optional<ProcessedMessage> processed = messages.findByUsernameAndRequestId(username, requestId);
        if (processed.isPresent()) {
            log.info("Repeated request {} of {}: answering with the saved response", requestId, username);
            return replay(processed.get(), fingerprint, responseType);
        }
        try {
            return transactions.execute(status -> {
                T response = processing.get();
                messages.saveAndFlush(new ProcessedMessage(username, requestId, fingerprint, Instant.now(),
                        json.writeValueAsString(response)));
                return response;
            });
        } catch (DataIntegrityViolationException e) {
            // A copy of this request was processed at the same moment and saved first: this copy has been rolled
            // back, and the client gets the response of the copy that won.
            return messages.findByUsernameAndRequestId(username, requestId)
                    .map(winner -> replay(winner, fingerprint, responseType))
                    .orElseThrow(() -> e);
        }
    }

    /** Deletes the messages older than the retention time; scheduled every hour. */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1H")
    public int purgeExpired() {
        int removed = messages.deleteProcessedBefore(Instant.now().minus(retention));
        if (removed > 0) {
            log.info("Removed {} processed messages older than {}", removed, retention);
        }
        return removed;
    }

    private <T> T replay(ProcessedMessage message, String fingerprint, Class<T> responseType) {
        if (!message.getFingerprint().equals(fingerprint)) {
            throw new ConflictException(
                    "requestId " + message.getRequestId() + " was already used for a different request");
        }
        return json.readValue(message.getResponse(), responseType);
    }

    private String fingerprint(String operation, Object request) {
        try {
            byte[] text = (operation + "\n" + json.writeValueAsString(request)).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}

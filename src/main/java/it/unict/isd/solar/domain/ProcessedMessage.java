package it.unict.isd.solar.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;

/**
 * A write request already processed, kept by the Idempotent Receiver (slide L11) to answer a repeated request with
 * the same response instead of applying the change again.
 *
 * <p>The key is the pair (user, request id), as in the slide ("that ID from that client"); the database refuses a
 * second row with the same key, which also stops two copies of a request that arrive at the same moment.
 */
@Entity
@Table(name = "processed_message",
        uniqueConstraints = @UniqueConstraint(columnNames = {"username", "request_id"}),
        indexes = @Index(columnList = "processed_at"))
public class ProcessedMessage {

    @Id
    @GeneratedValue
    private Long id;

    @Column(nullable = false)
    private String username;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    /** Hash of the operation and of the request body, to recognise an id reused for a different request. */
    @Column(nullable = false, length = 64)
    private String fingerprint;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    /** The response sent to the client, as JSON. */
    @Lob
    @Column(nullable = false)
    private String response;

    /** Required by JPA. */
    protected ProcessedMessage() {
    }

    public ProcessedMessage(String username, UUID requestId, String fingerprint, Instant processedAt,
            String response) {
        this.username = username;
        this.requestId = requestId;
        this.fingerprint = fingerprint;
        this.processedAt = processedAt;
        this.response = response;
    }

    public String getUsername() {
        return username;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public String getFingerprint() {
        return fingerprint;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }

    public String getResponse() {
        return response;
    }
}

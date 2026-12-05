package it.unict.isd.solar.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * Memento of the pattern of slide L10: a copy of the state of a {@link Reading} before a correction.
 *
 * <p>It has two interfaces, as in the pattern. The public one tells which reading and revision it belongs to, who
 * made the change and when: enough for the Caretaker to store, list and remove mementos. The state itself is
 * readable only from this package, that is by the Originator {@link Reading}, so nobody else can look inside or
 * alter it.
 *
 * <p>Mementos are stored in the database, so the history survives a restart. The reading is referred to by its id
 * only: the readings are never deleted, and mementos stay a separate record of the past.
 */
@Entity
@Table(name = "reading_memento",
        uniqueConstraints = @UniqueConstraint(columnNames = {"reading_id", "revision"}),
        indexes = @Index(columnList = "reading_id"))
public class ReadingMemento {

    @Id
    @GeneratedValue
    private Long id;

    @Column(name = "reading_id", nullable = false)
    private Long readingId;

    /** The revision of the saved state: 0 is the reading as it was imported or inserted. */
    @Column(nullable = false)
    private int revision;

    @Embedded
    private Measurements state;

    /** Who made the correction that replaced this state. */
    @Column(nullable = false)
    private String changedBy;

    /** When that correction was made. */
    @Column(nullable = false)
    private Instant changedAt;

    /** Required by JPA. */
    protected ReadingMemento() {
    }

    ReadingMemento(Long readingId, int revision, Measurements state, String changedBy, Instant changedAt) {
        this.readingId = readingId;
        this.revision = revision;
        this.state = state;
        this.changedBy = changedBy;
        this.changedAt = changedAt;
    }

    public Long getReadingId() {
        return readingId;
    }

    public int getRevision() {
        return revision;
    }

    public String getChangedBy() {
        return changedBy;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    /** Wide interface, for the Originator only. */
    Measurements state() {
        return state;
    }
}

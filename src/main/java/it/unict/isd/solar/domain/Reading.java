package it.unict.isd.solar.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;
import org.hibernate.annotations.ColumnDefault;

/**
 * One reading of the plant: the measurements of a 15-minute interval starting at {@link #getTime()}.
 *
 * <p>The {@code hour} and {@code month} columns of the dataset are not stored, because they are derived from
 * the timestamp. Timestamps are kept as they appear in the dataset (fixed offset, no daylight saving time).
 *
 * <p>A reading is the Originator of the Memento pattern (slide L10): before a correction it saves its own state in
 * a {@link ReadingMemento}, and it can return to that state to undo the correction. The state is the measurements
 * and the revision, the number of corrections in force (0 for a reading as imported).
 */
@Entity
@Table(name = "reading")
public class Reading {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "reading_seq")
    // Identifiers are reserved 1000 at a time, so the import can insert readings in JDBC batches
    @SequenceGenerator(name = "reading_seq", sequenceName = "reading_seq", allocationSize = 1000)
    private Long id;

    @Column(name = "reading_time", nullable = false, unique = true)
    private LocalDateTime time;

    @Embedded
    private Measurements measurements;

    @Column(nullable = false)
    @ColumnDefault("0")
    private int revision;

    /** Required by JPA. */
    protected Reading() {
    }

    public Reading(LocalDateTime time, Measurements measurements) {
        this.time = Objects.requireNonNull(time, "time");
        this.measurements = Objects.requireNonNull(measurements, "measurements");
    }

    public Long getId() {
        return id;
    }

    public LocalDateTime getTime() {
        return time;
    }

    /** The calendar day the reading belongs to. */
    public LocalDate getDate() {
        return time.toLocalDate();
    }

    public Measurements getMeasurements() {
        return measurements;
    }

    public int getRevision() {
        return revision;
    }

    /** Saves the current state, before a change made by {@code changedBy} at {@code changedAt}. */
    public ReadingMemento createMemento(String changedBy, Instant changedAt) {
        return new ReadingMemento(id, revision, measurements, changedBy, changedAt);
    }

    /** Goes back to a saved state: the measurements and the revision it had then. */
    public void setMemento(ReadingMemento memento) {
        if (!Objects.equals(memento.getReadingId(), id)) {
            throw new IllegalArgumentException("Memento of reading " + memento.getReadingId() + ", not of " + id);
        }
        this.measurements = memento.state();
        this.revision = memento.getRevision();
    }

    /** Replaces the measurements; the caller saves a memento first, so that the change can be undone. */
    public void correct(Measurements corrected) {
        this.measurements = Objects.requireNonNull(corrected, "corrected");
        this.revision++;
    }

    /**
     * The measurements kept in one of this reading's mementos, to show the correction history. Only the
     * Originator reads the content of a memento: the Caretaker that stores them cannot.
     */
    public Measurements measurementsSavedIn(ReadingMemento memento) {
        if (!Objects.equals(memento.getReadingId(), id)) {
            throw new IllegalArgumentException("Memento of reading " + memento.getReadingId() + ", not of " + id);
        }
        return memento.state();
    }

    @Override
    public String toString() {
        return "Reading[id=" + id + ", time=" + time + ", revision=" + revision + ", " + measurements + "]";
    }
}

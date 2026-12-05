package it.unict.isd.solar.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * One reading of the plant: the measurements of a 15-minute interval starting at {@link #getTime()}.
 *
 * <p>The {@code hour} and {@code month} columns of the dataset are not stored, because they are derived from
 * the timestamp. Timestamps are kept as they appear in the dataset (fixed offset, no daylight saving time).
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

    @Override
    public String toString() {
        return "Reading[id=" + id + ", time=" + time + ", " + measurements + "]";
    }
}

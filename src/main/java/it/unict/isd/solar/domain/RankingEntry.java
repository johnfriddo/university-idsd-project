package it.unict.isd.solar.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One position of a precomputed ranking of a period. For daily rankings {@link #getStart()} is the start of the
 * day; for hourly rankings, the start of the hour. The value is energy in Wh for production rankings, and
 * radiation for radiation rankings (Wh/m² for a day, mean GHI for an hour).
 */
@Entity
@Table(name = "ranking_entry", indexes = @Index(columnList = "periodId, kind, position"))
public class RankingEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    private Long id;

    private String periodId;

    @Enumerated(EnumType.STRING)
    private RankingKind kind;

    /** 1 for the highest value. */
    private int position;

    private LocalDateTime startTime;

    @Column(name = "ranking_value")
    private double value;

    protected RankingEntry() {
    }

    public RankingEntry(String periodId, RankingKind kind, int position, LocalDateTime startTime, double value) {
        this.periodId = periodId;
        this.kind = kind;
        this.position = position;
        this.startTime = startTime;
        this.value = value;
    }

    public String getPeriodId() {
        return periodId;
    }

    public RankingKind getKind() {
        return kind;
    }

    public int getPosition() {
        return position;
    }

    public LocalDateTime getStart() {
        return startTime;
    }

    public LocalDate getDate() {
        return startTime.toLocalDate();
    }

    public double getValue() {
        return value;
    }

    @Override
    public String toString() {
        return "RankingEntry[" + periodId + ", " + kind + " #" + position + ", " + startTime + ", " + value + "]";
    }
}

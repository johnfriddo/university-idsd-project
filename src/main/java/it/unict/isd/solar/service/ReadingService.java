package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.Measurements;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.domain.ReadingMemento;
import it.unict.isd.solar.repository.ReadingRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reading, inserting and correcting the single readings.
 *
 * <p>Every write recomputes the analyses of the periods that contain the day (its month, its year, the whole
 * dataset and the same month of the next year), so the stored results always match the readings. In phase 9 it
 * will also anchor the new version of the day on the blockchain.
 */
@Service
public class ReadingService {

    /** The dataset has one reading every 15 minutes. */
    static final int MINUTES_PER_READING = 15;

    private final ReadingRepository readings;
    private final CorrectionHistory history;
    private final AnalysisService analyses;

    public ReadingService(ReadingRepository readings, CorrectionHistory history, AnalysisService analyses) {
        this.readings = readings;
        this.history = history;
        this.analyses = analyses;
    }

    /** The readings of one day, ordered by time; empty for a day without data. */
    @Transactional(readOnly = true)
    public List<Reading> readingsOf(LocalDate day) {
        return readings.findByTimeGreaterThanEqualAndTimeLessThanOrderByTime(
                day.atStartOfDay(), day.plusDays(1).atStartOfDay());
    }

    /**
     * UC12: adds a reading, for instance one missing because of a gap in the series.
     *
     * @throws InvalidRequestException if the time is not the start of a 15-minute interval
     * @throws ConflictException       if a reading already exists at that time
     */
    @Transactional
    public Reading create(LocalDateTime time, Measurements measurements) {
        if (time.getMinute() % MINUTES_PER_READING != 0 || time.getSecond() != 0 || time.getNano() != 0) {
            throw new InvalidRequestException(
                    "A reading starts at a multiple of " + MINUTES_PER_READING + " minutes: " + time);
        }
        if (readings.existsByTime(time)) {
            throw new ConflictException("A reading at " + time + " already exists");
        }
        Reading reading = readings.save(new Reading(time, measurements));
        analyses.recomputePeriodsOf(reading.getDate());
        return reading;
    }

    /**
     * UC13: replaces the measurements of a reading, after saving its current state as a memento.
     *
     * @throws ReadingNotFoundException if the reading does not exist
     * @throws InvalidRequestException  if the new measurements equal the current ones
     */
    @Transactional
    public Reading correct(long id, Measurements corrected, String changedBy) {
        Reading reading = find(id);
        if (reading.getMeasurements().equals(corrected)) {
            throw new InvalidRequestException("The new values are equal to the current ones");
        }
        history.push(reading.createMemento(changedBy, Instant.now()));
        reading.correct(corrected);
        analyses.recomputePeriodsOf(reading.getDate());
        return reading;
    }

    /**
     * UC14: brings a reading back to the state it had before its last correction.
     *
     * @throws ReadingNotFoundException if the reading does not exist
     * @throws ConflictException        if the reading has no correction to undo
     */
    @Transactional
    public Reading undo(long id) {
        Reading reading = find(id);
        ReadingMemento previous = history.pop(id)
                .orElseThrow(() -> new ConflictException("Reading " + id + " has no correction to undo"));
        reading.setMemento(previous);
        analyses.recomputePeriodsOf(reading.getDate());
        return reading;
    }

    /** UC10: a reading with the states it had before each correction in force. */
    @Transactional(readOnly = true)
    public ReadingHistory history(long id) {
        return new ReadingHistory(find(id), history.list(id));
    }

    private Reading find(long id) {
        return readings.findById(id).orElseThrow(() -> new ReadingNotFoundException(id));
    }
}

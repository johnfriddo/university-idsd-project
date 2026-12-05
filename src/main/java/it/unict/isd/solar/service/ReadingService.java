package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.repository.ReadingRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Access to the single readings. Insertion and correction will be added with the corrections (phase 8). */
@Service
public class ReadingService {

    private final ReadingRepository readings;

    public ReadingService(ReadingRepository readings) {
        this.readings = readings;
    }

    /** The readings of one day, ordered by time; empty for a day without data. */
    @Transactional(readOnly = true)
    public List<Reading> readingsOf(LocalDate day) {
        return readings.findByTimeGreaterThanEqualAndTimeLessThanOrderByTime(
                day.atStartOfDay(), day.plusDays(1).atStartOfDay());
    }
}

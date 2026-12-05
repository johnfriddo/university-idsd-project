package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.domain.ReadingFigures;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Loads and stores {@link Reading}s. */
public interface ReadingRepository extends JpaRepository<Reading, Long> {

    boolean existsByTime(java.time.LocalDateTime time);

    /** The readings whose time falls in [from, to), ordered by time. */
    List<Reading> findByTimeGreaterThanEqualAndTimeLessThanOrderByTime(LocalDateTime from, LocalDateTime to);

    /** The figures the analyses need, for every reading, ordered by time. */
    @Query("""
            select new it.unict.isd.solar.domain.ReadingFigures(
                r.time, r.measurements.energyWh, r.measurements.ghi, r.measurements.isSun,
                r.measurements.weatherType)
            from Reading r
            order by r.time""")
    List<ReadingFigures> findAllFigures();
}

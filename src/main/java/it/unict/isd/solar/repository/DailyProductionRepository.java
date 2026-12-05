package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.DailyProduction;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Loads and stores the precomputed {@link DailyProduction} of each day. */
public interface DailyProductionRepository extends JpaRepository<DailyProduction, LocalDate> {

    /** The days with data between two days, both included, ordered by date. */
    List<DailyProduction> findByProductionDateBetweenOrderByProductionDate(LocalDate from, LocalDate to);
}

package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.MonthlyProduction;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Loads and stores the precomputed {@link MonthlyProduction} of each month, keyed by {@code 2019-06}. */
public interface MonthlyProductionRepository extends JpaRepository<MonthlyProduction, String> {

    /** The months with data whose first day is between two days, both included, ordered by month. */
    List<MonthlyProduction> findByFirstDayBetweenOrderByFirstDay(LocalDate from, LocalDate to);
}

package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.HourlyAverage;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Loads and stores the precomputed hourly profile of each period. */
public interface HourlyAverageRepository extends JpaRepository<HourlyAverage, Long> {

    List<HourlyAverage> findByPeriodIdOrderByHourOfDay(String periodId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from HourlyAverage h where h.periodId = :periodId")
    void deleteByPeriodId(String periodId);
}

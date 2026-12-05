package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.WeatherStatistics;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Loads and stores the precomputed weather statistics of each period. */
public interface WeatherStatisticsRepository extends JpaRepository<WeatherStatistics, Long> {

    List<WeatherStatistics> findByPeriodIdOrderByWeatherType(String periodId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from WeatherStatistics w where w.periodId = :periodId")
    void deleteByPeriodId(String periodId);
}

package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.PeriodSummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Loads and stores the precomputed {@link PeriodSummary} of each period, keyed by the period identifier. */
public interface PeriodSummaryRepository extends JpaRepository<PeriodSummary, String> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from PeriodSummary s where s.periodId = :periodId")
    void deleteByPeriodId(String periodId);
}

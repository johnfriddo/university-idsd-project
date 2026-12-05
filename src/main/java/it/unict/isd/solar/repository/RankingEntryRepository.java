package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.RankingEntry;
import it.unict.isd.solar.domain.RankingKind;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Loads and stores the precomputed rankings of each period. */
public interface RankingEntryRepository extends JpaRepository<RankingEntry, Long> {

    /** The first {@code limit} positions of a ranking, best first. */
    List<RankingEntry> findByPeriodIdAndKindAndPositionLessThanEqualOrderByPosition(
            String periodId, RankingKind kind, int limit);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from RankingEntry r where r.periodId = :periodId")
    void deleteByPeriodId(String periodId);
}

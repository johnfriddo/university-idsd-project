package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.ReadingMemento;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReadingMementoRepository extends JpaRepository<ReadingMemento, Long> {

    /** The mementos of a reading, newest first. */
    List<ReadingMemento> findByReadingIdOrderByRevisionDesc(Long readingId);

    Optional<ReadingMemento> findFirstByReadingIdOrderByRevisionDesc(Long readingId);
}

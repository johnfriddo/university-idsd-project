package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.ProcessedMessage;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** MessageDB of the Idempotent Receiver (slide L11): the requests already processed. */
public interface ProcessedMessageRepository extends JpaRepository<ProcessedMessage, Long> {

    Optional<ProcessedMessage> findByUsernameAndRequestId(String username, UUID requestId);

    /** Removes the messages processed before {@code limit}; returns how many. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Transactional
    @Query("delete from ProcessedMessage m where m.processedAt < :limit")
    int deleteProcessedBefore(Instant limit);
}

package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.ReadingMemento;
import it.unict.isd.solar.repository.ReadingMementoRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Caretaker of the Memento pattern (slide L10): keeps the mementos of the readings, one stack per reading, without
 * looking at what they contain. It only uses their public side: reading, revision, author and time.
 */
@Component
public class CorrectionHistory {

    private final ReadingMementoRepository mementos;

    public CorrectionHistory(ReadingMementoRepository mementos) {
        this.mementos = mementos;
    }

    public void push(ReadingMemento memento) {
        mementos.save(memento);
    }

    /** Removes and returns the most recent memento of a reading, if any. */
    public Optional<ReadingMemento> pop(long readingId) {
        Optional<ReadingMemento> latest = mementos.findFirstByReadingIdOrderByRevisionDesc(readingId);
        latest.ifPresent(mementos::delete);
        return latest;
    }

    /** The mementos of a reading, newest first. */
    public List<ReadingMemento> list(long readingId) {
        return mementos.findByReadingIdOrderByRevisionDesc(readingId);
    }
}

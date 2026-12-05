package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.domain.ReadingMemento;
import java.util.List;

/**
 * A reading and the states it had before each correction in force, newest first.
 */
public record ReadingHistory(Reading reading, List<ReadingMemento> previousStates) {
}

package it.unict.isd.solar.domain;

import java.time.Instant;

/**
 * Memento of the pattern of slide L10: an immutable copy of the state of a {@link Reading} before a correction.
 *
 * <p>Only the Originator {@link Reading} creates mementos and uses their values to restore itself. The Caretaker
 * ({@code ReadingService}) only stores them, one stack per reading, and gives them back for an undo, without
 * changing them. They are kept in the database, so the history survives a restart.
 *
 * @param readingId the reading the state belongs to
 * @param revision  the revision of the saved state (0 is the reading as imported or inserted)
 * @param changedBy who made the correction that replaced this state
 * @param changedAt when that correction was made
 */
public record ReadingMemento(
        Long readingId,
        int revision,
        int energyWh,
        double ghi,
        double temperature,
        boolean sun,
        int weatherType,
        String changedBy,
        Instant changedAt) {
}

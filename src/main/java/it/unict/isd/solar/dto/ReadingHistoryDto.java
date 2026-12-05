package it.unict.isd.solar.dto;

import java.util.List;

/** A reading and its previous states, newest first: undoing a correction goes back to the first one. */
public record ReadingHistoryDto(ReadingDto current, List<RevisionDto> revisions) {
}

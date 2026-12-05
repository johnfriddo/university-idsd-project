package it.unict.isd.solar.dto;

/**
 * Answer to an insertion, correction or undo: the reading as it is now. The state of its anchoring on the
 * blockchain will be added in phase 9.
 */
public record WriteResultDto(ReadingDto reading) {
}

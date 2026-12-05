package it.unict.isd.solar.dto;

import java.util.List;

/** The responses of a batch, in the same order as the requests. */
public record BatchResponseDto(List<SuggestionResponse> responses) {
}

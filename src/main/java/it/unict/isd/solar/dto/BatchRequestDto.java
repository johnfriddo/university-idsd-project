package it.unict.isd.solar.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** A batch of suggestion requests sent with one HTTP call (slide L11_RequestBatch). */
public record BatchRequestDto(@NotNull @Size(min = 1, max = 20) List<@NotNull @Valid SuggestionRequest> requests) {
}

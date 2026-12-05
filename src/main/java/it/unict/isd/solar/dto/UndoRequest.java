package it.unict.isd.solar.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Undo of the last correction of a reading (UC14).
 *
 * @param requestId unique id chosen by the client: sending the same request again does not undo two corrections
 */
public record UndoRequest(@NotNull UUID requestId) {
}

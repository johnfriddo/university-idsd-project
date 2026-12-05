package it.unict.isd.solar.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.Map;

/**
 * Request of the Request Batch pattern (slide L11): one suggestion asked inside a batch.
 *
 * @param requestId chosen by the client and unique in the batch, to match the response to the request
 * @param type      BEST_DAYS, BEST_MONTH, MONTH_VS_PREVIOUS_YEAR or BEST_WEATHER
 * @param params    the parameters of the type, as text (for instance {@code period} = {@code 2019})
 */
public record SuggestionRequest(@NotBlank String requestId, String type, Map<String, String> params) {

    public SuggestionRequest {
        params = params == null ? Map.of() : Map.copyOf(params);
    }
}

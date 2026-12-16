package it.unict.isd.solar.dto;

import java.util.Map;

/**
 * One request of a Request Batch (slide L11): the client collects several of them and sends them in one call.
 *
 * @param requestId chosen by the client, unique in the batch, to match the response
 * @param type      {@code BEST_DAYS} (parameters {@code period}, optional {@code limit} up to 10),
 *                  {@code BEST_MONTH} ({@code period}: the whole dataset or a year),
 *                  {@code MONTH_VS_PREVIOUS_YEAR} ({@code month}, like 2019-06) or
 *                  {@code BEST_WEATHER} ({@code period}; analyst and administrator only)
 * @param params    the parameters, as text
 */
public record SuggestionRequest(String requestId, String type, Map<String, String> params) {
}

package it.unict.isd.solar.dto;

import java.util.Map;

/**
 * The response to one request of a Request Batch (slide L11). The failure of one request does not stop the others:
 * it is reported here, with the HTTP status the same request would have received on its own.
 *
 * @param requestId the id of the request
 * @param status    200, or the error status (400, 403, 404, ...)
 * @param result    on success, label → value: the best days, the best month, the month and the same month of the
 *                  previous year, or the best weather condition with its average production
 * @param error     on failure, the reason
 */
public record SuggestionResponse(String requestId, int status, Map<String, Double> result, String error) {
}

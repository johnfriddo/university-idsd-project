package it.unict.isd.solar.dto;

/**
 * Response of the Request Batch pattern (slide L11): the outcome of one request of the batch.
 *
 * @param requestId the id of the request it answers
 * @param status    OK or ERROR
 * @param result    the suggestion when OK, otherwise null
 * @param error     the error when ERROR, otherwise null; the same format as the error of a single call
 */
public record SuggestionResponse(String requestId, String status, Object result, ErrorDto error) {

    public static final String OK = "OK";
    public static final String ERROR = "ERROR";

    public static SuggestionResponse ok(String requestId, Object result) {
        return new SuggestionResponse(requestId, OK, result, null);
    }

    public static SuggestionResponse error(String requestId, ErrorDto error) {
        return new SuggestionResponse(requestId, ERROR, null, error);
    }
}

package it.unict.isd.solar.batch;

import it.unict.isd.solar.service.InvalidRequestException;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Map;

/** Reads the text parameters of a suggestion request, rejecting missing or malformed values with a clear message. */
final class SuggestionParameters {

    private final Map<String, String> values;

    SuggestionParameters(Map<String, String> values) {
        this.values = values;
    }

    String text(String name) {
        String value = values.get(name);
        if (value == null || value.isBlank()) {
            throw new InvalidRequestException("Missing parameter '" + name + "'");
        }
        return value.trim();
    }

    int integer(String name, int defaultValue) {
        String value = values.get(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new InvalidRequestException("Parameter '" + name + "' is not an integer: '" + value + "'");
        }
    }

    YearMonth month(String name) {
        String value = text(name);
        try {
            return YearMonth.parse(value);
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("Parameter '" + name + "' is not a month like 2019-06: '" + value + "'");
        }
    }
}

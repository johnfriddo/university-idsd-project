package it.unict.isd.solar.importer;

import it.unict.isd.solar.domain.Measurements;
import it.unict.isd.solar.domain.Reading;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns the lines of {@code Renewable.csv} into {@link Reading}s.
 *
 * <p>Columns are found by name from the header, so their order does not matter. The derived columns
 * {@code hour} and {@code month} are ignored.
 */
public final class CsvReadingParser {

    static final String TIME = "Time";
    static final String ENERGY = "Energy delta[Wh]";
    static final String GHI = "GHI";
    static final String TEMPERATURE = "temp";
    static final String PRESSURE = "pressure";
    static final String HUMIDITY = "humidity";
    static final String WIND_SPEED = "wind_speed";
    static final String RAIN = "rain_1h";
    static final String SNOW = "snow_1h";
    static final String CLOUDS = "clouds_all";
    static final String IS_SUN = "isSun";
    static final String SUNLIGHT_TIME = "sunlightTime";
    static final String DAY_LENGTH = "dayLength";
    static final String SUNLIGHT_RATIO = "SunlightTime/daylength";
    static final String WEATHER_TYPE = "weather_type";

    static final List<String> REQUIRED_COLUMNS = List.of(TIME, ENERGY, GHI, TEMPERATURE, PRESSURE, HUMIDITY,
            WIND_SPEED, RAIN, SNOW, CLOUDS, IS_SUN, SUNLIGHT_TIME, DAY_LENGTH, SUNLIGHT_RATIO, WEATHER_TYPE);

    private static final String SEPARATOR = ",";
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Map<String, Integer> columnIndex = new HashMap<>();
    private final int columnCount;

    /**
     * @param headerLine the first line of the file
     * @throws CsvFormatException if a required column is missing
     */
    public CsvReadingParser(String headerLine) {
        String[] names = headerLine.strip().split(SEPARATOR, -1);
        for (int i = 0; i < names.length; i++) {
            columnIndex.put(names[i].strip(), i);
        }
        for (String required : REQUIRED_COLUMNS) {
            if (!columnIndex.containsKey(required)) {
                throw new CsvFormatException("Missing column '" + required + "' in the header");
            }
        }
        columnCount = names.length;
    }

    /**
     * @param line       a data line
     * @param lineNumber its position in the file, counting the header as line 1, used in error messages
     * @throws CsvFormatException if the line is malformed
     */
    public Reading parse(String line, long lineNumber) {
        String[] fields = line.strip().split(SEPARATOR, -1);
        if (fields.length != columnCount) {
            throw new CsvFormatException(
                    "Line " + lineNumber + ": expected " + columnCount + " fields, found " + fields.length);
        }
        try {
            LocalDateTime time = LocalDateTime.parse(field(fields, TIME), TIME_FORMAT);
            Measurements measurements = new Measurements(
                    integer(fields, ENERGY),
                    decimal(fields, GHI),
                    decimal(fields, TEMPERATURE),
                    integer(fields, PRESSURE),
                    integer(fields, HUMIDITY),
                    decimal(fields, WIND_SPEED),
                    decimal(fields, RAIN),
                    decimal(fields, SNOW),
                    integer(fields, CLOUDS),
                    flag(fields, IS_SUN),
                    integer(fields, SUNLIGHT_TIME),
                    integer(fields, DAY_LENGTH),
                    decimal(fields, SUNLIGHT_RATIO),
                    integer(fields, WEATHER_TYPE));
            return new Reading(time, measurements);
        } catch (DateTimeParseException | IllegalArgumentException e) {
            throw new CsvFormatException("Line " + lineNumber + ": " + e.getMessage(), e);
        }
    }

    private String field(String[] fields, String column) {
        return fields[columnIndex.get(column)].strip();
    }

    private int integer(String[] fields, String column) {
        String value = field(fields, column);
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("column '" + column + "' is not an integer: '" + value + "'");
        }
    }

    private double decimal(String[] fields, String column) {
        String value = field(fields, column);
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("column '" + column + "' is not a number: '" + value + "'");
        }
    }

    private boolean flag(String[] fields, String column) {
        return switch (field(fields, column)) {
            case "1" -> true;
            case "0" -> false;
            default -> throw new IllegalArgumentException(
                    "column '" + column + "' must be 0 or 1: '" + field(fields, column) + "'");
        };
    }
}

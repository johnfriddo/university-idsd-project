package it.unict.isd.solar.domain;

import java.util.Arrays;

/**
 * The meaning of the dataset's {@code weather_type} codes. The dataset does not document them: they were
 * deduced from the data, where each code matches a range of cloud cover or the presence of precipitation
 * (the cloud thresholds are those of OpenWeatherMap).
 */
public enum WeatherCondition {
    /** Cloud cover 0-10%, no precipitation. */
    CLEAR(1),
    /** Cloud cover 11-50%, no precipitation. */
    PARTLY_CLOUDY(2),
    /** Cloud cover 51-84%, no precipitation. */
    CLOUDY(3),
    /** Cloud cover 85-100%, no precipitation. */
    OVERCAST(4),
    /** Rain or snow, any cloud cover. */
    PRECIPITATION(5);

    private final int code;

    WeatherCondition(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    /**
     * @throws IllegalArgumentException if {@code code} is not between 1 and 5
     */
    public static WeatherCondition fromCode(int code) {
        return Arrays.stream(values())
                .filter(condition -> condition.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown weather type " + code));
    }
}

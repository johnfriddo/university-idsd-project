package it.unict.isd.solar.dto;

/**
 * Averages of the daytime readings with one weather condition.
 *
 * @param weatherType     code in the dataset, 1-5
 * @param condition       {@code CLEAR}, {@code PARTLY_CLOUDY}, {@code CLOUDY}, {@code OVERCAST} or
 *                        {@code PRECIPITATION}
 * @param readings        daytime readings with this condition
 * @param averageEnergyWh average energy of a 15-minute reading, in Wh
 * @param averageGhi      average GHI
 */
public record WeatherStatsDto(int weatherType, String condition, long readings, double averageEnergyWh,
        double averageGhi) {
}

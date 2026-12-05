package it.unict.isd.solar.domain;

import jakarta.persistence.Embeddable;

/**
 * The quantities measured in one 15-minute reading, as an immutable value object.
 *
 * <p>The values are not validated here on purpose: a reading altered directly in the database must still be
 * loadable, so that the blockchain verification can detect and report it. Input coming from the client is
 * validated at the boundary, on the request DTOs.
 *
 * @param energyWh         energy produced in the 15 minutes, in Wh ({@code Energy delta[Wh]})
 * @param ghi              global horizontal irradiance ({@code GHI}, declared in W/m²)
 * @param temperature      air temperature in °C ({@code temp})
 * @param pressure         atmospheric pressure in hPa
 * @param humidity         relative humidity in %
 * @param windSpeed        wind speed in m/s ({@code wind_speed})
 * @param rain1h           rain in the last hour, in mm ({@code rain_1h})
 * @param snow1h           snow in the last hour, in mm ({@code snow_1h})
 * @param cloudsAll        cloud cover in % ({@code clouds_all})
 * @param isSun            whether the sun is above the horizon ({@code isSun})
 * @param sunlightMinutes  minutes of daylight elapsed so far in the day ({@code sunlightTime})
 * @param dayLengthMinutes length of the day in minutes ({@code dayLength})
 * @param sunlightRatio    sunlightMinutes / dayLengthMinutes ({@code SunlightTime/daylength})
 * @param weatherType      weather condition, 1 (clear) to 5 (precipitation) ({@code weather_type})
 */
@Embeddable
public record Measurements(
        int energyWh,
        double ghi,
        double temperature,
        int pressure,
        int humidity,
        double windSpeed,
        double rain1h,
        double snow1h,
        int cloudsAll,
        boolean isSun,
        int sunlightMinutes,
        int dayLengthMinutes,
        double sunlightRatio,
        int weatherType) {
}

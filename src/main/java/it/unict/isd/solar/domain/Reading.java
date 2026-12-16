package it.unict.isd.solar.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * One reading of the plant: the quantities measured in the 15 minutes that start at {@link #getTime()}.
 *
 * <p>Only the columns of the dataset used by the analyses are kept. Timestamps are kept as they appear in the
 * dataset (fixed offset, no daylight saving time). The revision counts the corrections in force (0 for a reading
 * as imported).
 */
public class Reading {

    private final Long id;
    private final LocalDateTime time;
    private final int energyWh;
    private final double ghi;
    private final double temperature;
    private final boolean sun;
    private final int weatherType;
    private final int revision;

    /**
     * @param id          the database identifier, null for a reading not saved yet
     * @param time        start of the 15-minute interval ({@code Time})
     * @param energyWh    energy produced in the interval, in Wh ({@code Energy delta[Wh]})
     * @param ghi         global horizontal irradiance ({@code GHI})
     * @param temperature air temperature in °C ({@code temp})
     * @param sun         whether the sun is above the horizon ({@code isSun})
     * @param weatherType weather condition, 1 (clear) to 5 (precipitation) ({@code weather_type})
     * @param revision    corrections in force
     */
    public Reading(Long id, LocalDateTime time, int energyWh, double ghi, double temperature, boolean sun,
            int weatherType, int revision) {
        this.id = id;
        this.time = Objects.requireNonNull(time, "time");
        this.energyWh = energyWh;
        this.ghi = ghi;
        this.temperature = temperature;
        this.sun = sun;
        this.weatherType = weatherType;
        this.revision = revision;
    }

    public Long getId() {
        return id;
    }

    public LocalDateTime getTime() {
        return time;
    }

    /** The calendar day the reading belongs to. */
    public LocalDate getDate() {
        return time.toLocalDate();
    }

    public int getEnergyWh() {
        return energyWh;
    }

    public double getGhi() {
        return ghi;
    }

    public double getTemperature() {
        return temperature;
    }

    public boolean isSun() {
        return sun;
    }

    public int getWeatherType() {
        return weatherType;
    }

    public int getRevision() {
        return revision;
    }
}

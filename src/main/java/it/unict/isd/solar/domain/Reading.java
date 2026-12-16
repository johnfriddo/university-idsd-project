package it.unict.isd.solar.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * One reading of the plant: the quantities measured in the 15 minutes that start at {@link #getTime()}.
 *
 * <p>Only the columns of the dataset used by the analyses are kept. Timestamps are kept as they appear in the
 * dataset (fixed offset, no daylight saving time). The values are not validated here on purpose: a reading altered
 * directly in the database must still be loadable, so that the blockchain verification can report it.
 *
 * <p>A reading is the Originator of the Memento pattern (slide L10): before a correction it saves its own state in a
 * {@link ReadingMemento}, and it can go back to that state to undo the correction. The state is the measured values
 * and the revision, the number of corrections in force (0 for a reading as imported or inserted).
 */
public class Reading {

    private final Long id;
    private final LocalDateTime time;
    private int energyWh;
    private double ghi;
    private double temperature;
    private boolean sun;
    private int weatherType;
    private int revision;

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

    /** The same reading with the identifier assigned by the database. */
    public Reading withId(long newId) {
        return new Reading(newId, time, energyWh, ghi, temperature, sun, weatherType, revision);
    }

    /** Saves the current state, before a correction made by {@code changedBy} at {@code changedAt}. */
    public ReadingMemento createMemento(String changedBy, Instant changedAt) {
        return new ReadingMemento(id, revision, energyWh, ghi, temperature, sun, weatherType, changedBy, changedAt);
    }

    /** Goes back to a saved state: the values and the revision it had then. */
    public void restore(ReadingMemento memento) {
        if (!Objects.equals(memento.readingId(), id)) {
            throw new IllegalArgumentException("Memento of reading " + memento.readingId() + ", not of " + id);
        }
        energyWh = memento.energyWh();
        ghi = memento.ghi();
        temperature = memento.temperature();
        sun = memento.sun();
        weatherType = memento.weatherType();
        revision = memento.revision();
    }

    /** Takes the values of {@code corrected}; the caller saves a memento first, so the change can be undone. */
    public void correct(Reading corrected) {
        energyWh = corrected.energyWh;
        ghi = corrected.ghi;
        temperature = corrected.temperature;
        sun = corrected.sun;
        weatherType = corrected.weatherType;
        revision++;
    }

    /** Whether the measured values are equal to those of {@code other} (time and revision are not compared). */
    public boolean hasSameValuesAs(Reading other) {
        return energyWh == other.energyWh && Double.compare(ghi, other.ghi) == 0
                && Double.compare(temperature, other.temperature) == 0 && sun == other.sun
                && weatherType == other.weatherType;
    }

    /**
     * The text that certifies this reading on the blockchain: time and values in a fixed order and format, so the
     * same reading always gives the same text and anyone can recompute it. Decimal numbers are written without
     * trailing zeros. Example: {@code 2017-06-04T10:00|energyWh=957|ghi=48.3|temperature=16.6|isSun=1|weatherType=5}.
     */
    public String canonicalText() {
        return time + "|energyWh=" + energyWh + "|ghi=" + plain(ghi) + "|temperature=" + plain(temperature)
                + "|isSun=" + (sun ? 1 : 0) + "|weatherType=" + weatherType;
    }

    private static String plain(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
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

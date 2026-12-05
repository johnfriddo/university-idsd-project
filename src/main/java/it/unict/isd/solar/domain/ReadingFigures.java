package it.unict.isd.solar.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * The part of a reading the analyses need, loaded without the overhead of a managed entity.
 *
 * @param time        start of the 15-minute interval
 * @param energyWh    energy produced, in Wh
 * @param ghi         global horizontal irradiance
 * @param isSun       whether the sun is above the horizon
 * @param weatherType weather condition, 1 to 5
 */
public record ReadingFigures(LocalDateTime time, int energyWh, double ghi, boolean isSun, int weatherType) {

    public LocalDate date() {
        return time.toLocalDate();
    }

    /** The start of the hour the reading belongs to. */
    public LocalDateTime hourStart() {
        return time.withMinute(0).withSecond(0).withNano(0);
    }
}

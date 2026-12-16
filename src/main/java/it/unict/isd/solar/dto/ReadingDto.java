package it.unict.isd.solar.dto;

import java.time.LocalDateTime;

/** Data Transfer Object (slide L5) of one reading of a day. */
public record ReadingDto(
        Long id,
        LocalDateTime time,
        int energyWh,
        double ghi,
        double temperature,
        boolean sun,
        int weatherType) {
}

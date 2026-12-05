package it.unict.isd.solar.dto;

/**
 * All the quantities measured in one reading. It works as a bulk accessor: the values travel together in one
 * object instead of one call per value.
 */
public record ReadingValuesDto(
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

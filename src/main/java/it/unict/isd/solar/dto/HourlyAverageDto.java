package it.unict.isd.solar.dto;

/**
 * Average production of one hour of the day over the days of the period that have readings in it.
 *
 * @param hour            hour of the day, 0-23
 * @param averageEnergyWh average energy produced in that hour, in Wh
 * @param daysWithData    days the average is computed on
 */
public record HourlyAverageDto(int hour, double averageEnergyWh, int daysWithData) {
}

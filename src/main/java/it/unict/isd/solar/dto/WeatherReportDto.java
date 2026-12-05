package it.unict.isd.solar.dto;

import java.util.List;

/** Production by weather condition in a period, daytime readings only. */
public record WeatherReportDto(PeriodDto period, List<WeatherStatsDto> byWeatherType) {
}

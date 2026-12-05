package it.unict.isd.solar.dto;

import java.util.List;

/** The four rankings of a period, in a single response. */
public record RankingsDto(
        PeriodDto period,
        List<DayValueDto> topProductionDays,
        List<HourValueDto> topProductionHours,
        List<DayValueDto> topRadiationDays,
        List<HourValueDto> topRadiationHours) {
}

package it.unict.isd.solar.facade;

import it.unict.isd.solar.domain.Analysis;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.dto.ReadingDto;
import it.unict.isd.solar.dto.ReportDto;
import it.unict.isd.solar.service.AnalysisService;
import it.unict.isd.solar.service.ReadingService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Remote Facade (slide L5_RemoteFacadeDTO): the coarse-grained interface the client calls through the REST
 * controller. One call gives everything a screen needs (for instance all the analyses of a period in one
 * {@link ReportDto}), so the client makes few calls over the network.
 *
 * <p>It contains no domain logic: it delegates to the services and translates between domain objects and DTOs,
 * playing the role of the Assembler.
 */
@Component
public class SolarFacade {

    private final AnalysisService analyses;
    private final ReadingService readings;

    public SolarFacade(AnalysisService analyses, ReadingService readings) {
        this.analyses = analyses;
        this.readings = readings;
    }

    // ---------------------------------------------------------------- analyses

    public List<String> periods() {
        return analyses.periods();
    }

    public ReportDto report(String period) {
        Analysis a = analyses.analysis(period);
        return new ReportDto(a.period(), a.firstDay(), a.lastDay(), a.totalWh(), a.daysWithData(),
                a.dailyAverageWh(), a.hourlyAverageWh(), a.dailyWh(), a.monthlyTotalWh(), a.monthlyDailyAverageWh(),
                a.topProductionDays(), a.topProductionHours(), a.topRadiationDays(), a.topRadiationHours(),
                a.bestMonth(), a.bestMonthWh(), a.previousYearWh());
    }

    /** Average production of a daytime reading for each weather condition, 1 (clear) to 5 (precipitation). */
    public Map<String, Double> weather(String period) {
        return analyses.analysis(period).weatherAverageWh();
    }

    // ---------------------------------------------------------------- readings

    public List<ReadingDto> readingsOf(LocalDate day) {
        return readings.readingsOf(day).stream().map(SolarFacade::toDto).toList();
    }

    // ---------------------------------------------------------------- Assembler

    private static ReadingDto toDto(Reading reading) {
        return new ReadingDto(reading.getId(), reading.getTime(), reading.getEnergyWh(), reading.getGhi(),
                reading.getTemperature(), reading.isSun(), reading.getWeatherType());
    }
}

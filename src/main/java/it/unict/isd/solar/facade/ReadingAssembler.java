package it.unict.isd.solar.facade;

import it.unict.isd.solar.domain.Measurements;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.dto.DayReadingsDto;
import it.unict.isd.solar.dto.ReadingDto;
import it.unict.isd.solar.dto.ReadingValuesDto;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Assembler (slide L5_RemoteFacadeDTO): converts readings into DTOs. The domain objects never leave the server;
 * the client only sees the DTOs.
 */
@Component
public class ReadingAssembler {

    public DayReadingsDto writeDayDto(LocalDate day, List<Reading> readings) {
        return new DayReadingsDto(day, readings.stream().map(this::writeDto).toList());
    }

    public ReadingDto writeDto(Reading reading) {
        return new ReadingDto(reading.getId(), reading.getTime(), writeValuesDto(reading.getMeasurements()));
    }

    public ReadingValuesDto writeValuesDto(Measurements m) {
        return new ReadingValuesDto(m.energyWh(), m.ghi(), m.temperature(), m.pressure(), m.humidity(),
                m.windSpeed(), m.rain1h(), m.snow1h(), m.cloudsAll(), m.isSun(), m.sunlightMinutes(),
                m.dayLengthMinutes(), m.sunlightRatio(), m.weatherType());
    }
}

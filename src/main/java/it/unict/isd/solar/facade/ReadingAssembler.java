package it.unict.isd.solar.facade;

import it.unict.isd.solar.domain.Measurements;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.domain.ReadingMemento;
import it.unict.isd.solar.dto.DayReadingsDto;
import it.unict.isd.solar.dto.ReadingDto;
import it.unict.isd.solar.dto.ReadingHistoryDto;
import it.unict.isd.solar.dto.ReadingValuesDto;
import it.unict.isd.solar.dto.RevisionDto;
import it.unict.isd.solar.dto.WriteResultDto;
import it.unict.isd.solar.service.ReadingHistory;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Assembler (slide L5_RemoteFacadeDTO): converts readings into DTOs and back. The domain objects never leave the
 * server; the client only sees the DTOs. {@link #readMeasurements} turns the bulk accessor sent by the client into
 * the measurements of the domain, like {@code AlbumAssembler.updateAlbum} in the example of the slides.
 */
@Component
public class ReadingAssembler {

    public DayReadingsDto writeDayDto(LocalDate day, List<Reading> readings) {
        return new DayReadingsDto(day, readings.stream().map(this::writeDto).toList());
    }

    public ReadingDto writeDto(Reading reading) {
        return new ReadingDto(reading.getId(), reading.getTime(), writeValuesDto(reading.getMeasurements()),
                reading.getRevision());
    }

    public WriteResultDto writeResultDto(Reading reading) {
        return new WriteResultDto(writeDto(reading));
    }

    /** The values of the previous states are read through the reading, the only one that may open a memento. */
    public ReadingHistoryDto writeHistoryDto(ReadingHistory history) {
        Reading reading = history.reading();
        return new ReadingHistoryDto(writeDto(reading),
                history.previousStates().stream().map(memento -> writeRevisionDto(reading, memento)).toList());
    }

    public Measurements readMeasurements(ReadingValuesDto v) {
        return new Measurements(v.energyWh(), v.ghi(), v.temperature(), v.pressure(), v.humidity(), v.windSpeed(),
                v.rain1h(), v.snow1h(), v.cloudsAll(), v.isSun(), v.sunlightMinutes(), v.dayLengthMinutes(),
                v.sunlightRatio(), v.weatherType());
    }

    private RevisionDto writeRevisionDto(Reading reading, ReadingMemento memento) {
        return new RevisionDto(memento.getRevision(), memento.getChangedAt(), memento.getChangedBy(),
                writeValuesDto(reading.measurementsSavedIn(memento)));
    }

    public ReadingValuesDto writeValuesDto(Measurements m) {
        return new ReadingValuesDto(m.energyWh(), m.ghi(), m.temperature(), m.pressure(), m.humidity(),
                m.windSpeed(), m.rain1h(), m.snow1h(), m.cloudsAll(), m.isSun(), m.sunlightMinutes(),
                m.dayLengthMinutes(), m.sunlightRatio(), m.weatherType());
    }
}

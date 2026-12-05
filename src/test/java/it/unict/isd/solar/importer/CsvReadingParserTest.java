package it.unict.isd.solar.importer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import it.unict.isd.solar.domain.Measurements;
import it.unict.isd.solar.domain.Reading;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class CsvReadingParserTest {

    private static final String HEADER = "Time,Energy delta[Wh],GHI,temp,pressure,humidity,wind_speed,rain_1h,"
            + "snow_1h,clouds_all,isSun,sunlightTime,dayLength,SunlightTime/daylength,weather_type,hour,month";

    @Test
    void parsesEveryColumnOfALine() {
        CsvReadingParser parser = new CsvReadingParser(HEADER);

        Reading reading = parser.parse(
                "2017-06-04 10:00:00,957,48.3,16.6,1007,89,2.0,0.92,0.0,100,1,465,1005,0.46,5,10,6", 2);

        assertThat(reading.getTime()).isEqualTo(LocalDateTime.of(2017, 6, 4, 10, 0));
        assertThat(reading.getMeasurements()).isEqualTo(
                new Measurements(957, 48.3, 16.6, 1007, 89, 2.0, 0.92, 0.0, 100, true, 465, 1005, 0.46, 5));
    }

    @Test
    void parsesNightReadings() {
        CsvReadingParser parser = new CsvReadingParser(HEADER);

        Reading reading = parser.parse(
                "2017-06-01 02:00:00,0,0.0,11.1,1019,84,5.0,0.0,0.0,43,0,0,1005,0.0,2,2,6", 2);

        assertThat(reading.getMeasurements().isSun()).isFalse();
        assertThat(reading.getMeasurements().energyWh()).isZero();
    }

    @Test
    void findsColumnsByNameWhateverTheirOrder() {
        String reordered = "weather_type,Time,GHI,Energy delta[Wh],temp,pressure,humidity,wind_speed,rain_1h,"
                + "snow_1h,clouds_all,isSun,sunlightTime,dayLength,SunlightTime/daylength";
        CsvReadingParser parser = new CsvReadingParser(reordered);

        Reading reading = parser.parse(
                "5,2017-06-04 10:00:00,48.3,957,16.6,1007,89,2.0,0.92,0.0,100,1,465,1005,0.46", 2);

        assertThat(reading.getMeasurements().energyWh()).isEqualTo(957);
        assertThat(reading.getMeasurements().ghi()).isEqualTo(48.3);
        assertThat(reading.getMeasurements().weatherType()).isEqualTo(5);
    }

    @Test
    void rejectsAHeaderWithoutARequiredColumn() {
        String withoutGhi = HEADER.replace(",GHI,", ",");

        assertThatThrownBy(() -> new CsvReadingParser(withoutGhi))
                .isInstanceOf(CsvFormatException.class)
                .hasMessageContaining("GHI");
    }

    @Test
    void rejectsALineWithMissingFields() {
        CsvReadingParser parser = new CsvReadingParser(HEADER);

        assertThatThrownBy(() -> parser.parse("2017-06-04 10:00:00,957,48.3", 7))
                .isInstanceOf(CsvFormatException.class)
                .hasMessageContaining("Line 7")
                .hasMessageContaining("expected 17 fields, found 3");
    }

    @Test
    void rejectsANonNumericValue() {
        CsvReadingParser parser = new CsvReadingParser(HEADER);

        assertThatThrownBy(() -> parser.parse(
                "2017-06-04 10:00:00,abc,48.3,16.6,1007,89,2.0,0.92,0.0,100,1,465,1005,0.46,5,10,6", 12))
                .isInstanceOf(CsvFormatException.class)
                .hasMessageContaining("Line 12")
                .hasMessageContaining("Energy delta[Wh]");
    }

    @Test
    void rejectsAMalformedTimestamp() {
        CsvReadingParser parser = new CsvReadingParser(HEADER);

        assertThatThrownBy(() -> parser.parse(
                "04/06/2017 10:00,957,48.3,16.6,1007,89,2.0,0.92,0.0,100,1,465,1005,0.46,5,10,6", 3))
                .isInstanceOf(CsvFormatException.class)
                .hasMessageContaining("Line 3");
    }

    @Test
    void rejectsASunFlagOtherThanZeroOrOne() {
        CsvReadingParser parser = new CsvReadingParser(HEADER);

        assertThatThrownBy(() -> parser.parse(
                "2017-06-04 10:00:00,957,48.3,16.6,1007,89,2.0,0.92,0.0,100,2,465,1005,0.46,5,10,6", 4))
                .isInstanceOf(CsvFormatException.class)
                .hasMessageContaining("isSun");
    }
}

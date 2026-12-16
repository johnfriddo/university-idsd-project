package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.Reading;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The Repository layer: the only class that talks to the database, with plain SQL through Spring's
 * {@link JdbcClient}. The tables are created by {@code schema.sql}. The services ask for domain objects and never see
 * SQL, so the database could change without touching them.
 *
 * <p>Times of the readings are passed to the driver as {@link LocalDateTime}, without any time zone conversion: the
 * dataset uses a fixed offset, and a time like 2017-03-26 02:00, which does not exist in a zone with daylight saving
 * time, must be stored as it is.
 */
@Repository
public class SolarRepository {

    private static final String READING_COLUMNS =
            "id, reading_time, energy_wh, ghi, temperature, is_sun, weather_type, revision";

    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    public SolarRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    // ---------------------------------------------------------------- readings

    public long countReadings() {
        return jdbc.sql("SELECT COUNT(*) FROM reading").query(Long.class).single();
    }

    /** Inserts many readings with one JDBC batch, used by the import. */
    public void insertReadings(List<Reading> readings) {
        batch.batchUpdate("INSERT INTO reading (reading_time, energy_wh, ghi, temperature, is_sun, weather_type, "
                + "revision) VALUES (?, ?, ?, ?, ?, ?, ?)", readings, readings.size(), (statement, reading) -> {
                    statement.setObject(1, reading.getTime());
                    statement.setInt(2, reading.getEnergyWh());
                    statement.setDouble(3, reading.getGhi());
                    statement.setDouble(4, reading.getTemperature());
                    statement.setBoolean(5, reading.isSun());
                    statement.setInt(6, reading.getWeatherType());
                    statement.setInt(7, reading.getRevision());
                });
    }

    /** Every reading, ordered by time. */
    public List<Reading> findAllReadings() {
        return jdbc.sql("SELECT " + READING_COLUMNS + " FROM reading ORDER BY reading_time")
                .query(SolarRepository::reading).list();
    }

    /** The readings of one day, ordered by time. */
    public List<Reading> findReadingsOf(LocalDate day) {
        return jdbc.sql("SELECT " + READING_COLUMNS + " FROM reading WHERE reading_time >= ? AND reading_time < ? "
                        + "ORDER BY reading_time")
                .params(day.atStartOfDay(), day.plusDays(1).atStartOfDay())
                .query(SolarRepository::reading).list();
    }

    private static Reading reading(ResultSet row, int rowNumber) throws SQLException {
        return new Reading(row.getLong("id"), row.getObject("reading_time", LocalDateTime.class),
                row.getInt("energy_wh"), row.getDouble("ghi"), row.getDouble("temperature"),
                row.getBoolean("is_sun"), row.getInt("weather_type"), row.getInt("revision"));
    }
}

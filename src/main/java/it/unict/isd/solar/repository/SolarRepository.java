package it.unict.isd.solar.repository;

import it.unict.isd.solar.domain.Analysis;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.domain.ReadingMemento;
import it.unict.isd.solar.security.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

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
    private final JsonMapper json;

    public SolarRepository(JdbcClient jdbc, JdbcTemplate batch, JsonMapper json) {
        this.jdbc = jdbc;
        this.batch = batch;
        this.json = json;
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

    /** Inserts one reading and returns it with the identifier assigned by the database. */
    public Reading insertReading(Reading reading) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO reading (reading_time, energy_wh, ghi, temperature, is_sun, weather_type, revision) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)")
                .params(reading.getTime(), reading.getEnergyWh(), reading.getGhi(), reading.getTemperature(),
                        reading.isSun(), reading.getWeatherType(), reading.getRevision())
                .update(key, "id");
        return reading.withId(key.getKeyAs(Long.class));
    }

    /** Saves the values and the revision of an existing reading. */
    public void updateReading(Reading reading) {
        jdbc.sql("UPDATE reading SET energy_wh = ?, ghi = ?, temperature = ?, is_sun = ?, weather_type = ?, "
                        + "revision = ? WHERE id = ?")
                .params(reading.getEnergyWh(), reading.getGhi(), reading.getTemperature(), reading.isSun(),
                        reading.getWeatherType(), reading.getRevision(), reading.getId())
                .update();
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

    public Optional<Reading> findReading(long id) {
        return jdbc.sql("SELECT " + READING_COLUMNS + " FROM reading WHERE id = ?")
                .param(id).query(SolarRepository::reading).optional();
    }

    public boolean existsReadingAt(LocalDateTime time) {
        return jdbc.sql("SELECT COUNT(*) FROM reading WHERE reading_time = ?")
                .param(time).query(Long.class).single() > 0;
    }

    private static Reading reading(ResultSet row, int rowNumber) throws SQLException {
        return new Reading(row.getLong("id"), row.getObject("reading_time", LocalDateTime.class),
                row.getInt("energy_wh"), row.getDouble("ghi"), row.getDouble("temperature"),
                row.getBoolean("is_sun"), row.getInt("weather_type"), row.getInt("revision"));
    }

    // ---------------------------------------------------------------- mementos (stack per reading)

    public void pushMemento(ReadingMemento memento) {
        jdbc.sql("INSERT INTO reading_memento (reading_id, revision, energy_wh, ghi, temperature, is_sun, "
                        + "weather_type, changed_by, changed_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")
                .params(memento.readingId(), memento.revision(), memento.energyWh(), memento.ghi(),
                        memento.temperature(), memento.sun(), memento.weatherType(), memento.changedBy(),
                        memento.changedAt().atOffset(ZoneOffset.UTC))
                .update();
    }

    /** Removes and returns the most recent memento of a reading, if any. */
    public Optional<ReadingMemento> popMemento(long readingId) {
        Optional<ReadingMemento> latest = findMementos(readingId).stream().findFirst();
        latest.ifPresent(memento -> jdbc.sql("DELETE FROM reading_memento WHERE reading_id = ? AND revision = ?")
                .params(readingId, memento.revision()).update());
        return latest;
    }

    /** The mementos of a reading, newest first. */
    public List<ReadingMemento> findMementos(long readingId) {
        return jdbc.sql("SELECT * FROM reading_memento WHERE reading_id = ? ORDER BY revision DESC")
                .param(readingId)
                .query((row, n) -> new ReadingMemento(row.getLong("reading_id"), row.getInt("revision"),
                        row.getInt("energy_wh"), row.getDouble("ghi"), row.getDouble("temperature"),
                        row.getBoolean("is_sun"), row.getInt("weather_type"), row.getString("changed_by"),
                        row.getObject("changed_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    // ---------------------------------------------------------------- analyses (one JSON document per period)

    public void saveAnalysis(Analysis analysis) {
        jdbc.sql("MERGE INTO analysis (period, result) KEY (period) VALUES (?, ?)")
                .params(analysis.period(), json.writeValueAsString(analysis))
                .update();
    }

    public Optional<Analysis> findAnalysis(String period) {
        return jdbc.sql("SELECT result FROM analysis WHERE period = ?")
                .param(period).query(String.class).optional()
                .map(text -> json.readValue(text, Analysis.class));
    }

    public void deleteAnalysis(String period) {
        jdbc.sql("DELETE FROM analysis WHERE period = ?").param(period).update();
    }

    public void deleteAllAnalyses() {
        jdbc.sql("DELETE FROM analysis").update();
    }

    /** The periods with stored analyses: the whole dataset, then the years, then the months, in time order. */
    public List<String> findPeriods() {
        return jdbc.sql("SELECT period FROM analysis ORDER BY CASE WHEN period = 'all' THEN 0 "
                        + "WHEN LENGTH(period) = 4 THEN 1 ELSE 2 END, period")
                .query(String.class).list();
    }

    // ---------------------------------------------------------------- users

    public long countUsers() {
        return jdbc.sql("SELECT COUNT(*) FROM app_user").query(Long.class).single();
    }

    public void insertUser(String username, String passwordHash, Role role) {
        jdbc.sql("INSERT INTO app_user (username, password_hash, role) VALUES (?, ?, ?)")
                .params(username, passwordHash, role.name()).update();
    }

    public Optional<String> findPasswordHash(String username) {
        return jdbc.sql("SELECT password_hash FROM app_user WHERE username = ?")
                .param(username).query(String.class).optional();
    }

    public Optional<Role> findRole(String username) {
        return jdbc.sql("SELECT role FROM app_user WHERE username = ?")
                .param(username).query(String.class).optional().map(Role::valueOf);
    }

    // ---------------------------------------------------------------- processed write requests

    /** The reading written by a request already executed, if any. */
    public Optional<Long> findProcessedRequest(String username, String requestId) {
        return jdbc.sql("SELECT reading_id FROM processed_request WHERE username = ? AND request_id = ?")
                .params(username, requestId).query(Long.class).optional();
    }

    public void saveProcessedRequest(String username, String requestId, long readingId) {
        jdbc.sql("INSERT INTO processed_request (username, request_id, reading_id) VALUES (?, ?, ?)")
                .params(username, requestId, readingId).update();
    }
}

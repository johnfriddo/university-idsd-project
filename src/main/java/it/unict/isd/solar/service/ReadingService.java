package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.domain.ReadingMemento;
import it.unict.isd.solar.repository.SolarRepository;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * The single readings: import of the dataset, reading, insertion, correction and undo.
 *
 * <ul>
 *   <li><b>Memento (slide L10).</b> This service is the Caretaker: before a correction it asks the reading (the
 *       Originator) for a memento of its state and pushes it on the stack of that reading; an undo pops the latest
 *       memento and gives it back to the reading. It never changes a memento.</li>
 *   <li><b>Idempotent Receiver (slide L11).</b> Every write carries an id chosen by the client. The id is saved with
 *       the write, in the same transaction; a request that arrives again with the same id (for instance resent by
 *       the client after a network error) is not applied twice: the reading it wrote is returned.</li>
 *   <li>Every write recomputes the analyses of the periods of its day and records the new root of the day, in the
 *       same transaction; after the commit the root is sent to the blockchain. Writes run one at a time, because
 *       each one recomputes analyses that the next one reads.</li>
 * </ul>
 */
@Service
public class ReadingService {

    /** The dataset has one reading every 15 minutes. */
    static final int MINUTES_PER_READING = 15;
    static final int MAX_REQUEST_ID_LENGTH = 64;
    /** Readings written to the database with one JDBC batch during the import. */
    private static final int CHUNK_SIZE = 1000;
    private static final DateTimeFormatter CSV_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final List<String> CSV_COLUMNS =
            List.of("Time", "Energy delta[Wh]", "GHI", "temp", "isSun", "weather_type");

    private final SolarRepository repository;
    private final AnalysisService analyses;
    private final AnchorService anchors;
    private final TransactionTemplate transactions;

    public ReadingService(SolarRepository repository, AnalysisService analyses, AnchorService anchors,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.analyses = analyses;
        this.anchors = anchors;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    // ---------------------------------------------------------------- import

    /**
     * Imports the dataset if the database holds no readings. The columns are found by name from the header, so their
     * order does not matter. The import runs in one transaction: a malformed line leaves the database empty instead
     * of half filled.
     *
     * @return the number of readings imported, 0 if the database already had readings
     * @throws IllegalArgumentException if the file is malformed (nothing is imported)
     * @throws UncheckedIOException     if the file cannot be read (nothing is imported)
     */
    public int importIfEmpty(Path csvFile) {
        if (repository.countReadings() > 0) {
            return 0;
        }
        return transactions.execute(status -> {
            try (BufferedReader reader = Files.newBufferedReader(csvFile, StandardCharsets.UTF_8)) {
                String header = reader.readLine();
                if (header == null) {
                    throw new IllegalArgumentException("The file is empty: " + csvFile);
                }
                String[] names = header.strip().split(",", -1);
                Map<String, Integer> columns = columnIndex(names, csvFile);
                List<Reading> chunk = new ArrayList<>(CHUNK_SIZE);
                int imported = 0;
                long lineNumber = 1;
                String line;
                while ((line = reader.readLine()) != null) {
                    lineNumber++;
                    if (!line.isBlank()) {
                        chunk.add(parse(line, lineNumber, columns, names.length));
                    }
                    if (chunk.size() == CHUNK_SIZE) {
                        repository.insertReadings(chunk);
                        imported += chunk.size();
                        chunk.clear();
                    }
                }
                repository.insertReadings(chunk);
                return imported + chunk.size();
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + csvFile, e);
            }
        });
    }

    private static Map<String, Integer> columnIndex(String[] names, Path csvFile) {
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < names.length; i++) {
            index.put(names[i].strip(), i);
        }
        for (String column : CSV_COLUMNS) {
            if (!index.containsKey(column)) {
                throw new IllegalArgumentException("Missing column '" + column + "' in " + csvFile);
            }
        }
        return index;
    }

    private static Reading parse(String line, long lineNumber, Map<String, Integer> columns, int width) {
        String[] fields = line.strip().split(",", -1);
        if (fields.length != width) {
            throw new IllegalArgumentException("Line " + lineNumber + ": expected " + width + " fields, found "
                    + fields.length);
        }
        try {
            String sun = fields[columns.get("isSun")].strip();
            if (!sun.equals("0") && !sun.equals("1")) {
                throw new IllegalArgumentException("isSun must be 0 or 1: '" + sun + "'");
            }
            return new Reading(null,
                    LocalDateTime.parse(fields[columns.get("Time")].strip(), CSV_TIME),
                    Integer.parseInt(fields[columns.get("Energy delta[Wh]")].strip()),
                    Double.parseDouble(fields[columns.get("GHI")].strip()),
                    Double.parseDouble(fields[columns.get("temp")].strip()),
                    sun.equals("1"),
                    Integer.parseInt(fields[columns.get("weather_type")].strip()),
                    0);
        } catch (DateTimeParseException | IllegalArgumentException e) {
            throw new IllegalArgumentException("Line " + lineNumber + ": " + e.getMessage(), e);
        }
    }

    // ---------------------------------------------------------------- reading

    /** The readings of one day, ordered by time; empty for a day without data. */
    public List<Reading> readingsOf(LocalDate day) {
        return repository.findReadingsOf(day);
    }

    /** @throws ResponseStatusException 404 if the reading does not exist */
    public Reading find(long id) {
        return repository.findReading(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Reading " + id + " not found"));
    }

    /** The states of a reading before each correction in force, newest first. */
    public List<ReadingMemento> history(long id) {
        find(id);
        return repository.findMementos(id);
    }

    // ---------------------------------------------------------------- writes

    /**
     * Adds a reading, for instance one missing because of a gap in the series.
     *
     * @param draft the time and the values of the new reading
     * @throws ResponseStatusException 400 if the time is in the future or not the start of a 15-minute interval,
     *                                 409 if a reading already exists at that time
     */
    public Reading create(String username, String requestId, Reading draft) {
        return idempotent(username, requestId, () -> {
            LocalDateTime time = draft.getTime();
            if (time.getMinute() % MINUTES_PER_READING != 0 || time.getSecond() != 0 || time.getNano() != 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "A reading starts at a multiple of " + MINUTES_PER_READING + " minutes: " + time);
            }
            if (time.isAfter(LocalDateTime.now())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A reading cannot be in the future: " + time);
            }
            if (repository.existsReadingAt(time)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A reading at " + time + " already exists");
            }
            return repository.insertReading(new Reading(null, time, draft.getEnergyWh(), draft.getGhi(),
                    draft.getTemperature(), draft.isSun(), draft.getWeatherType(), 0));
        });
    }

    /**
     * Replaces the values of a reading, after saving its current state as a memento.
     *
     * @param values the new values (time and revision are ignored)
     * @throws ResponseStatusException 404 if the reading does not exist, 400 if nothing changes
     */
    public Reading correct(String username, String requestId, long id, Reading values) {
        return idempotent(username, requestId, () -> {
            Reading reading = find(id);
            if (reading.hasSameValuesAs(values)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The new values are equal to the current ones");
            }
            repository.pushMemento(reading.createMemento(username, Instant.now()));
            reading.correct(values);
            repository.updateReading(reading);
            return reading;
        });
    }

    /**
     * Brings a reading back to the state it had before its last correction.
     *
     * @throws ResponseStatusException 404 if the reading does not exist, 409 if it has no correction to undo
     */
    public Reading undo(String username, String requestId, long id) {
        return idempotent(username, requestId, () -> {
            Reading reading = find(id);
            ReadingMemento previous = repository.popMemento(id).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.CONFLICT, "Reading " + id + " has no correction to undo"));
            reading.restore(previous);
            repository.updateReading(reading);
            return reading;
        });
    }

    /**
     * Idempotent Receiver: runs a write once per user and request id. The write, the analyses of its day, the new
     * root of the day and the request id are saved in one transaction; writes run one at a time.
     */
    private synchronized Reading idempotent(String username, String requestId, Supplier<Reading> write) {
        if (requestId == null || requestId.isBlank() || requestId.length() > MAX_REQUEST_ID_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Every write needs an Idempotency-Key header of 1 to " + MAX_REQUEST_ID_LENGTH + " characters");
        }
        Reading written = transactions.execute(status -> {
            Optional<Long> done = repository.findProcessedRequest(username, requestId);
            if (done.isPresent()) {
                return find(done.get());
            }
            Reading reading = write.get();
            analyses.recomputePeriodsOf(reading.getDate());
            anchors.recordDay(reading.getDate());
            repository.saveProcessedRequest(username, requestId, reading.getId());
            return reading;
        });
        anchors.sendInBackground();
        return written;
    }
}

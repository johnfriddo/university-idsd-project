package it.unict.isd.solar.service;

import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.repository.SolarRepository;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The single readings: import of the dataset and reading. */
@Service
public class ReadingService {

    /** Readings written to the database with one JDBC batch during the import. */
    private static final int CHUNK_SIZE = 1000;
    private static final DateTimeFormatter CSV_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final List<String> CSV_COLUMNS =
            List.of("Time", "Energy delta[Wh]", "GHI", "temp", "isSun", "weather_type");

    private final SolarRepository repository;
    private final TransactionTemplate transactions;

    public ReadingService(SolarRepository repository, PlatformTransactionManager transactionManager) {
        this.repository = repository;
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
}

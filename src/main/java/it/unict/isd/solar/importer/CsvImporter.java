package it.unict.isd.solar.importer;

import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.repository.ReadingRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Imports the dataset into the database once.
 *
 * <p>The import is idempotent: if the database already holds readings, the file is not read again. It is also
 * atomic: it runs in a single transaction, so a malformed line leaves the database empty instead of half
 * filled (a half-filled database would otherwise be skipped by every later import).
 */
@Component
public class CsvImporter {

    /** Readings written to the database at a time; the persistence context is emptied after each chunk. */
    static final int CHUNK_SIZE = 1000;

    private final ReadingRepository readings;

    @PersistenceContext
    private EntityManager entityManager;

    public CsvImporter(ReadingRepository readings) {
        this.readings = readings;
    }

    /**
     * Imports {@code csvFile} if the database holds no readings.
     *
     * @throws CsvFormatException   if the file is malformed (nothing is imported)
     * @throws UncheckedIOException if the file cannot be read (nothing is imported)
     */
    @Transactional
    public ImportResult importIfEmpty(Path csvFile) {
        long existing = readings.count();
        if (existing > 0) {
            return ImportResult.skipped(existing);
        }
        try (BufferedReader reader = Files.newBufferedReader(csvFile, StandardCharsets.UTF_8)) {
            String header = reader.readLine();
            if (header == null) {
                throw new CsvFormatException("The file is empty: " + csvFile);
            }
            CsvReadingParser parser = new CsvReadingParser(header);
            List<Reading> chunk = new ArrayList<>(CHUNK_SIZE);
            long imported = 0;
            long lineNumber = 1;
            String line;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank()) {
                    continue;
                }
                chunk.add(parser.parse(line, lineNumber));
                if (chunk.size() == CHUNK_SIZE) {
                    imported += save(chunk);
                }
            }
            imported += save(chunk);
            return ImportResult.imported(imported);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + csvFile, e);
        }
    }

    /** Writes a chunk and frees the memory held by the persistence context. */
    private int save(List<Reading> chunk) {
        int size = chunk.size();
        if (size > 0) {
            readings.saveAll(chunk);
            entityManager.flush();
            entityManager.clear();
            chunk.clear();
        }
        return size;
    }
}

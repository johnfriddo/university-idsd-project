package it.unict.isd.solar.importer;

/**
 * Outcome of an import.
 *
 * @param performed whether the file was read, or skipped because the database already held readings
 * @param readings  readings imported, or readings already present when the import was skipped
 */
public record ImportResult(boolean performed, long readings) {

    static ImportResult imported(long readings) {
        return new ImportResult(true, readings);
    }

    static ImportResult skipped(long existingReadings) {
        return new ImportResult(false, existingReadings);
    }
}

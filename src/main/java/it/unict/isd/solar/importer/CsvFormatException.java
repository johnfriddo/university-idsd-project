package it.unict.isd.solar.importer;

/** Thrown when the dataset file does not have the expected format. */
public class CsvFormatException extends RuntimeException {

    public CsvFormatException(String message) {
        super(message);
    }

    public CsvFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}

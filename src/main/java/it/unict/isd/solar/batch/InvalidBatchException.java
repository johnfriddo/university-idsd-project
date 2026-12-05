package it.unict.isd.solar.batch;

import it.unict.isd.solar.service.InvalidRequestException;

/**
 * The batch as a whole cannot be processed, for instance because two requests share the same id and their
 * responses could not be told apart. Answered with 400 for the whole batch.
 */
public class InvalidBatchException extends InvalidRequestException {

    public InvalidBatchException(String message) {
        super(message);
    }
}

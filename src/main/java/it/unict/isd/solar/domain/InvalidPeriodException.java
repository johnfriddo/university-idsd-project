package it.unict.isd.solar.domain;

/** Thrown when a period identifier is malformed. */
public class InvalidPeriodException extends IllegalArgumentException {

    public InvalidPeriodException(String periodId) {
        super("Invalid period '" + periodId + "': expected 'all', a year such as '2019' or a month such as "
                + "'2019-06'");
    }
}

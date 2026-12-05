package it.unict.isd.solar.service;

/** Thrown when a well-formed period has no data, such as a year outside the dataset. */
public class PeriodNotFoundException extends NotFoundException {

    public PeriodNotFoundException(String periodId) {
        super("No data for period '" + periodId + "'");
    }
}

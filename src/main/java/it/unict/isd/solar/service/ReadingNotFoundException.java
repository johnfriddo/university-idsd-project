package it.unict.isd.solar.service;

public class ReadingNotFoundException extends NotFoundException {

    public ReadingNotFoundException(long id) {
        super("No reading with id " + id);
    }
}

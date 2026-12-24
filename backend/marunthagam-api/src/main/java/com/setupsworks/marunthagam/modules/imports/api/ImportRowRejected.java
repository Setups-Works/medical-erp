package com.setupsworks.marunthagam.modules.imports.api;

import java.util.List;

/**
 * Thrown by {@link ImportHandler#create} when a row that passed validation can no longer be created (another person
 * added the same record in between). The import turns it into an error row and carries on with the others.
 */
public class ImportRowRejected extends RuntimeException {

    private final transient List<RowError> errors;

    public ImportRowRejected(List<RowError> errors) {
        super(errors.isEmpty() ? "Row rejected" : errors.get(0).message());
        this.errors = List.copyOf(errors);
    }

    public List<RowError> errors() {
        return errors;
    }
}

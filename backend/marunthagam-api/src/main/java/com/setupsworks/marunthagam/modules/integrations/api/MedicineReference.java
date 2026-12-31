package com.setupsworks.marunthagam.modules.integrations.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Port to an Indian medicine data source (INT-11; the first adapter is DrugDB, INT-12). Only the typed search text or
 * a product id ever leaves Marunthagam, never tenant or personal data. The catalogue is never stored: a pharmacy keeps only
 * the products it saves (DrugDB terms, R-46).
 */
public interface MedicineReference {

    /** Matches for what the user typed. Throws {@link MedicineLookupException} when there is no answer. */
    SearchResult search(String query, int limit);

    /** One product by the provider's id (DrugDB: DDID…). Throws {@link MedicineLookupException}. */
    Product product(String productId);

    /** Name of the active provider ("drugdb", "none"), stored as the source of anything it fills. */
    String source();

    /**
     * What a search found. {@code notes} tells the user when the provider guessed (fuzzy spelling, a unit it dropped).
     */
    record SearchResult(String query, int total, List<Hit> hits, Notes notes) {
    }

    record Notes(boolean fuzzy, String searchedAs, boolean unitIgnored, List<String> ignored) {

        public static final Notes NONE = new Notes(false, null, false, List.of());
    }

    record Hit(String productId, String name, String composition, String dosageForm, String manufacturer,
            String packaging, BigDecimal mrp) {
    }

    /** Only what the Add medicine form fills (the long leaflet text is not kept in Marunthagam). */
    record Product(String productId, String name, String composition, String dosageForm, String manufacturer,
            String packType, BigDecimal packQuantity, String packaging, BigDecimal mrp, String status,
            List<String> primaryUse, String therapeuticClass, String source, Instant fetchedAt) {
    }

    enum Failure { NOT_FOUND, RATE_LIMITED, UNAVAILABLE }

    class MedicineLookupException extends RuntimeException {

        private final Failure failure;
        private final Integer retryAfterSeconds;

        public MedicineLookupException(Failure failure, String message) {
            this(failure, message, null);
        }

        public MedicineLookupException(Failure failure, String message, Integer retryAfterSeconds) {
            super(message);
            this.failure = failure;
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public Failure failure() {
            return failure;
        }

        /** From the provider's Retry-After on a 429, when it sent one. */
        public Integer retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }
}

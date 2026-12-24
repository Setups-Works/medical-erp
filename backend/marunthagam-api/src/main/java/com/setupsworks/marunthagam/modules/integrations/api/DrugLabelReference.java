package com.setupsworks.marunthagam.modules.integrations.api;

import java.time.Instant;
import java.util.List;

/**
 * Port to a drug label reference (INT-10, openFDA). Reference only: the text is for a pharmacist to read next to a
 * medicine (CAT-21) and is never used to fill billing, tax or compliance fields. Only the typed name or a label
 * {@code set_id} leaves Marunthagam, never tenant or personal data.
 */
public interface DrugLabelReference {

    /** Labels matching a brand or generic name. Empty when the source has none. Throws {@link LabelLookupException}. */
    List<Label> search(String name, int limit);

    /** One label by its {@code set_id}. Throws {@link LabelLookupException} (NOT_FOUND when there is none). */
    Label label(String setId);

    /** "openfda" or "none"; stored as the source of anything shown from it. */
    String source();

    /** Only the parts a pharmacist reads; the rest of the leaflet is not kept in Marunthagam. */
    record Label(String setId, List<String> brandNames, List<String> genericNames, String manufacturer,
            List<String> routes, String purpose, String indications, String warnings, String effectiveDate,
            String source, Instant fetchedAt, Leaflet leaflet) {
    }

    /** The other leaflet sections of the reference panel (CAT-21); any may be null. */
    record Leaflet(String boxedWarning, String dosage, String contraindications, String interactions, String pregnancy,
            String storage) {
    }

    enum Failure { NOT_FOUND, RATE_LIMITED, UNAVAILABLE }

    class LabelLookupException extends RuntimeException {

        private final Failure failure;
        private final Integer retryAfterSeconds;

        public LabelLookupException(Failure failure, String message) {
            this(failure, message, null);
        }

        public LabelLookupException(Failure failure, String message, Integer retryAfterSeconds) {
            super(message);
            this.failure = failure;
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public Failure failure() {
            return failure;
        }

        /** From Retry-After on a 429, when the provider sent one. */
        public Integer retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }
}

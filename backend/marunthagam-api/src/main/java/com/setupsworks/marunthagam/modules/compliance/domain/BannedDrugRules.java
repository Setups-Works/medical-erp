package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/**
 * Rules of the banned / recalled drug list (CAT-12, CMP-06), shared by the request (layer 2), the service (layer 3) and
 * the tests; the table's constraints mirror the static ones. All of them are the builder's choices, Prakalya to confirm
 * (R-28): a ban names a medicine as a whole, a recall may name one batch; the notice date is not in the future; a lift
 * date is not before the notice and not in the future; an entry is never edited or deleted.
 */
public final class BannedDrugRules {

    /** Anything but control characters. */
    public static final String TEXT_PATTERN = "[^\\p{Cntrl}]*";
    public static final String TEXT_MESSAGE = "Remove line breaks and other control characters.";
    public static final int TITLE_MAX = 200;
    public static final int BATCH_MAX = 40;
    public static final int REFERENCE_MAX = 100;
    public static final int SOURCE_MAX = 300;
    public static final int REASON_MAX = 300;
    public static final int LIFT_NOTE_MIN = 3;
    public static final int LIFT_NOTE_MAX = 200;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private BannedDrugRules() {
    }

    public enum Kind {
        BANNED("Banned"), RECALLED("Recalled");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** Any case; empty for an unknown text. */
        public static Optional<Kind> parse(String text) {
            return text == null ? Optional.empty() : Arrays.stream(values())
                    .filter(k -> k.name().equals(text.strip().toUpperCase(Locale.ROOT))).findFirst();
        }
    }

    public enum Status {
        ACTIVE("Active"), LIFTED("Lifted");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public static Optional<Status> parse(String text) {
            return text == null ? Optional.empty() : Arrays.stream(values())
                    .filter(s -> s.name().equals(text.strip().toUpperCase(Locale.ROOT))).findFirst();
        }
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    /** Trimmed with runs of spaces collapsed; blank becomes null. */
    public static String tidy(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.strip().replaceAll("\\s+", " ");
    }

    /** Only a recall names a batch: a ban covers the medicine whatever its batch. */
    public static void batch(Kind kind, String batchNo) {
        if (batchNo != null && kind != Kind.RECALLED) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_BANNED_BATCH_ONLY_FOR_RECALL",
                    "A batch number can only be given for a recall.").setProperty("field", "batchNo");
        }
    }

    /** The notice date must be a real date that has happened. */
    public static void notifiedOn(LocalDate notifiedOn, LocalDate today) {
        if (notifiedOn == null || notifiedOn.isAfter(today)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_BANNED_NOTIFIED_DATE_INVALID",
                    "The notice date can't be in the future.").setProperty("field", "notifiedOn");
        }
    }

    /** Lifted on or after the notice date and not in the future. */
    public static void liftedOn(LocalDate liftedOn, LocalDate notifiedOn, LocalDate today) {
        if (liftedOn == null || liftedOn.isAfter(today)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_BANNED_LIFT_DATE_INVALID",
                    "The date it was lifted can't be in the future.").setProperty("field", "liftedOn");
        }
        if (liftedOn.isBefore(notifiedOn)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_BANNED_LIFT_DATE_INVALID",
                    "The date it was lifted can't be before the notice date.").setProperty("field", "liftedOn");
        }
    }
}

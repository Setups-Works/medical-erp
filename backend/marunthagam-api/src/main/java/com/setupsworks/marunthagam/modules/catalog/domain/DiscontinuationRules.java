package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/**
 * The rules of flagging a medicine discontinued (CAT-28). One source for the limits and messages: the request record,
 * the service and the Zod form all say the same thing, and the migration's CHECKs hold the shape.
 * "Mine, Prakalya to confirm": date not in the future, reason 3 to 200 characters, replacement must be another active
 * medicine that is not itself discontinued.
 */
public final class DiscontinuationRules {

    public static final int REASON_MIN = 3;
    public static final int REASON_MAX = 200;
    /**
     * Reason after trimming: 3 to 200 characters, no control characters. The first and last character are not spaces,
     * so the length rule applies to the trimmed text.
     */
    public static final String REASON = "\\s*[^\\s\\p{Cntrl}][^\\p{Cntrl}]{1,198}[^\\s\\p{Cntrl}]\\s*";
    public static final String REASON_MESSAGE = "Give a reason of 3 to 200 characters.";
    public static final String DATE_REQUIRED_MESSAGE = "Choose the date it was discontinued.";
    public static final String DATE_FUTURE_MESSAGE = "The date can't be in the future.";
    public static final String INACTIVE_MESSAGE = "Make this medicine active before marking it discontinued.";
    public static final String REPLACEMENT_SELF_MESSAGE = "A medicine can't replace itself.";
    public static final String REPLACEMENT_INACTIVE_MESSAGE = "The replacement must be an active medicine.";
    public static final String REPLACEMENT_DISCONTINUED_MESSAGE = "The replacement is itself discontinued. Choose another one.";
    public static final String REPLACEMENT_UNKNOWN_MESSAGE = "Choose a replacement from your medicines.";

    /**
     * "Today" for the business day. Indian pharmacies (Marunthagam's market) work in IST; there is no per-tenant time zone
     * setting yet, so a late-evening entry is not refused as "tomorrow" because the server runs in UTC.
     */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private DiscontinuationRules() {
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    /** Trimmed reason; null when blank. */
    public static String tidyReason(String reason) {
        return reason == null || reason.isBlank() ? null : reason.trim();
    }

    /** The date and reason the request must carry; the web layer already checks the shape, this is the safety net. */
    public static void checkDateAndReason(LocalDate date, String reason, LocalDate today) {
        if (date == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED", DATE_REQUIRED_MESSAGE);
        }
        if (reason == null || reason.length() < REASON_MIN || reason.length() > REASON_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED", REASON_MESSAGE);
        }
        if (date.isAfter(today)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_DISCONTINUE_DATE_FUTURE",
                    DATE_FUTURE_MESSAGE);
        }
    }

    /** Only an active medicine can be flagged (a discontinued medicine stays active: it is a flag, not a deactivation). */
    public static void ensureCanBeFlagged(boolean active) {
        if (!active) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_DISCONTINUE_INACTIVE",
                    INACTIVE_MESSAGE);
        }
    }

    /**
     * A replacement is another medicine of the same tenant (the caller looked it up tenant-scoped, so "not found"
     * covers another tenant's), active, and not discontinued itself.
     *
     * @param found null when the medicine doesn't exist for this tenant
     */
    public static void ensureValidReplacement(java.util.UUID itemId, java.util.UUID replacementId, Candidate found) {
        if (itemId.equals(replacementId)) {
            throw invalidReplacement(REPLACEMENT_SELF_MESSAGE);
        }
        if (found == null) {
            throw invalidReplacement(REPLACEMENT_UNKNOWN_MESSAGE);
        }
        if (!found.active()) {
            throw invalidReplacement(REPLACEMENT_INACTIVE_MESSAGE);
        }
        if (found.discontinued()) {
            throw invalidReplacement(REPLACEMENT_DISCONTINUED_MESSAGE);
        }
    }

    /** What the rule needs to know about a possible replacement. */
    public record Candidate(boolean active, boolean discontinued) {
    }

    private static MarunthagamException invalidReplacement(String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_REPLACEMENT_INVALID", message);
    }
}

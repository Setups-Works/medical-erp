package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** Pure rules of the prescription gate: no database, no clock of its own. */
public final class PrescriptionGateRules {

    public static final String NOT_FOUND = "COMPLIANCE_PRESCRIPTION_NOT_FOUND";
    public static final String REQUIRED = "COMPLIANCE_PRESCRIPTION_REQUIRED";
    public static final String BRANCH_MISMATCH = "COMPLIANCE_PRESCRIPTION_BRANCH_MISMATCH";
    public static final String LINKED_ELSEWHERE = "COMPLIANCE_PRESCRIPTION_LINKED_ELSEWHERE";
    public static final String DATE_MISSING = "COMPLIANCE_PRESCRIPTION_DATE_MISSING";
    public static final String EXPIRED = "COMPLIANCE_PRESCRIPTION_EXPIRED";

    private PrescriptionGateRules() {
    }

    /** What the rules know about the prescription given; null in place of the whole record = not found. */
    public record Given(UUID branchId, UUID linkedInvoiceId, LocalDate rxDate) {
    }

    /**
     * The first problem, or null when the prescription is fine. {@code validityDays} null = the validity setting is off.
     * A prescription dated in the future is not "old", so it passes the age rule.
     */
    public static String problem(Given rx, UUID billingBranchId, UUID invoiceId, Integer validityDays, LocalDate today) {
        if (rx == null) {
            return NOT_FOUND;
        }
        if (!rx.branchId().equals(billingBranchId)) {
            return BRANCH_MISMATCH;
        }
        if (rx.linkedInvoiceId() != null && !rx.linkedInvoiceId().equals(invoiceId)) {
            return LINKED_ELSEWHERE;
        }
        if (validityDays != null) {
            if (rx.rxDate() == null) {
                return DATE_MISSING;
            }
            if (ChronoUnit.DAYS.between(rx.rxDate(), today) > validityDays) {
                return EXPIRED;
            }
        }
        return null;
    }

    public static String message(String code, Integer validityDays) {
        return switch (code) {
            case REQUIRED -> "This bill has medicines that need a prescription. Capture it first.";
            case NOT_FOUND -> "This prescription doesn't exist.";
            case BRANCH_MISMATCH -> "This prescription was captured at another branch.";
            case LINKED_ELSEWHERE -> "This prescription is already linked to another sale.";
            case DATE_MISSING -> "This prescription has no date, so its age can't be checked.";
            case EXPIRED -> "This prescription is older than " + validityDays + " days.";
            default -> "This sale can't go ahead without a valid prescription.";
        };
    }
}

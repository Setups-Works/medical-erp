package com.setupsworks.marunthagam.modules.returns.domain;

import java.time.LocalDate;
import java.util.Locale;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/**
 * Field rules of a customer claim that differ from a supplier claim; quantity, rate and credit amount reuse
 * {@link SupplierClaimRules} (same patterns, same messages). ⚠ Every limit is this task's own (Prakalya to confirm);
 * the CHECKs in V202612191400 repeat them.
 */
public final class CustomerClaimRules {

    public static final int INVOICE_REF_MAX = 40;
    public static final int BATCH_NO_MAX = SupplierClaimRules.BATCH_NO_MAX;

    private CustomerClaimRules() {
    }

    /** The batch is optional (a short supply is not about one batch); blank means none. */
    public static String optionalBatchNo(String text, String field) {
        String t = SupplierClaimRules.clean(text);
        if (t != null && t.length() > BATCH_NO_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_BATCH_INVALID",
                    "The batch number can be up to " + BATCH_NO_MAX + " characters.").setProperty("field", field);
        }
        return t;
    }

    public static String invoiceRef(String text) {
        String t = SupplierClaimRules.clean(text);
        if (t != null && t.length() > INVOICE_REF_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CUSTOMER_CLAIM_INVOICE_REF_INVALID",
                    "The bill number can be up to " + INVOICE_REF_MAX + " characters.").setProperty("field", "invoiceRef");
        }
        return t;
    }

    /** Our credit note can't be dated in the future, nor before the claim was recorded. */
    public static void checkCreditNoteDate(LocalDate creditNoteDate, LocalDate claimDate, LocalDate today) {
        if (creditNoteDate == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_DATE_INVALID",
                    "Enter the date on the credit note.").setProperty("field", "creditNoteDate");
        }
        if (creditNoteDate.isAfter(today)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_DATE_INVALID",
                    "The credit note date can't be after today.").setProperty("field", "creditNoteDate");
        }
        if (creditNoteDate.isBefore(claimDate)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_DATE_INVALID",
                    "The credit note date can't be before the claim was recorded.").setProperty("field", "creditNoteDate");
        }
    }

    /** Duplicate key of a line: medicine + batch (none counts as one; case and edge spaces ignored). */
    public static String lineKey(Object itemId, String batchNo) {
        return itemId + "|" + (batchNo == null ? "" : batchNo.strip().toLowerCase(Locale.ROOT));
    }

    public static final String EXPIRY_RETURN = "EXPIRY_RETURN";
    public static final String BREAKAGE_RETURN = "BREAKAGE_RETURN";

    /** The tenant's return policy (settings {@code returns.retailer_*}); off until the tenant turns it on. */
    public record Policy(boolean expiryEnabled, int expiryDaysBefore, int expiryDaysAfter, boolean breakageEnabled,
            int breakageDays) {
    }

    /** An expiry return needs the batch's expiry date, and the date must be inside the tenant's window. */
    public static void checkExpiryReturn(Policy policy, LocalDate expiry, LocalDate claimDate, String field) {
        if (!policy.expiryEnabled()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CUSTOMER_CLAIM_POLICY_OFF",
                    "Expiry returns from retailers are not switched on. Ask the owner to turn them on in Settings.")
                    .setProperty("field", "claimType");
        }
        if (expiry == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CUSTOMER_CLAIM_EXPIRY_REQUIRED",
                    "Enter the expiry date of the batch.").setProperty("field", field);
        }
        if (expiry.isAfter(claimDate.plusDays(policy.expiryDaysBefore()))) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CUSTOMER_CLAIM_POLICY_TOO_EARLY",
                    "We take back stock that expires within " + policy.expiryDaysBefore()
                            + " days. This batch expires later than that.").setProperty("field", field);
        }
        if (expiry.isBefore(claimDate.minusDays(policy.expiryDaysAfter()))) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CUSTOMER_CLAIM_POLICY_TOO_LATE",
                    "We take back stock that expired up to " + policy.expiryDaysAfter()
                            + " days ago. This batch expired earlier than that.").setProperty("field", field);
        }
    }

    /** A breakage return needs the retailer's bill date, and the claim must be within the tenant's window of it. */
    public static void checkBreakageReturn(Policy policy, LocalDate invoiceDate, LocalDate claimDate) {
        if (!policy.breakageEnabled()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CUSTOMER_CLAIM_POLICY_OFF",
                    "Breakage returns from retailers are not switched on. Ask the owner to turn them on in Settings.")
                    .setProperty("field", "claimType");
        }
        if (invoiceDate == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CUSTOMER_CLAIM_INVOICE_DATE_REQUIRED",
                    "Enter the date of the retailer's bill.").setProperty("field", "invoiceDate");
        }
        if (invoiceDate.isAfter(claimDate)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CUSTOMER_CLAIM_INVOICE_DATE_INVALID",
                    "The bill date can't be after today.").setProperty("field", "invoiceDate");
        }
        if (invoiceDate.plusDays(policy.breakageDays()).isBefore(claimDate)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CUSTOMER_CLAIM_POLICY_TOO_LATE",
                    "Breakage must be reported within " + policy.breakageDays() + " days of the bill.")
                    .setProperty("field", "invoiceDate");
        }
    }
}

package com.setupsworks.meno.modules.returns.domain;

import java.time.LocalDate;
import java.util.Locale;

import com.setupsworks.meno.common.error.MenoException;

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
            throw new MenoException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_BATCH_INVALID",
                    "The batch number can be up to " + BATCH_NO_MAX + " characters.").setProperty("field", field);
        }
        return t;
    }

    public static String invoiceRef(String text) {
        String t = SupplierClaimRules.clean(text);
        if (t != null && t.length() > INVOICE_REF_MAX) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "RETURNS_CUSTOMER_CLAIM_INVOICE_REF_INVALID",
                    "The bill number can be up to " + INVOICE_REF_MAX + " characters.").setProperty("field", "invoiceRef");
        }
        return t;
    }

    /** Our credit note can't be dated in the future, nor before the claim was recorded. */
    public static void checkCreditNoteDate(LocalDate creditNoteDate, LocalDate claimDate, LocalDate today) {
        if (creditNoteDate == null) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_DATE_INVALID",
                    "Enter the date on the credit note.").setProperty("field", "creditNoteDate");
        }
        if (creditNoteDate.isAfter(today)) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_DATE_INVALID",
                    "The credit note date can't be after today.").setProperty("field", "creditNoteDate");
        }
        if (creditNoteDate.isBefore(claimDate)) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_DATE_INVALID",
                    "The credit note date can't be before the claim was recorded.").setProperty("field", "creditNoteDate");
        }
    }

    /** Duplicate key of a line: medicine + batch (none counts as one; case and edge spaces ignored). */
    public static String lineKey(Object itemId, String batchNo) {
        return itemId + "|" + (batchNo == null ? "" : batchNo.strip().toLowerCase(Locale.ROOT));
    }
}

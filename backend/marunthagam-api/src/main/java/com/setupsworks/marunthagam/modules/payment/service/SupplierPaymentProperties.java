package com.setupsworks.marunthagam.modules.payment.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Supplier payment settings that are configuration, not code (rule 13). All are the builder's choice (Prakalya to
 * confirm).
 * <ul>
 * <li>{@code chequeModeCodes}: codes of the payment-mode master that are cheques. Empty (the default) = the master
 * has no "cheque" marker, so cheque details are optional for every mode; non-empty = a mode in the list needs the
 * cheque details and any other mode must not carry them.</li>
 * <li>{@code maxFutureDays}: how many days after today a payment may be dated (0 = not in the future).</li>
 * <li>{@code maxPdcDays}: how far after the payment date a cheque may be dated.</li>
 * <li>{@code countPdcBeforeClearance}: a RECORDED post-dated cheque counts as paid on the supplier pages from its
 * payment date (true) or only once it is marked CLEARED (false).</li>
 * <li>{@code maxAllocations}: most bills one payment may be allocated to.</li>
 * </ul>
 */
@ConfigurationProperties("meno.payment")
public record SupplierPaymentProperties(
        @DefaultValue List<String> chequeModeCodes,
        @DefaultValue("0") int maxFutureDays,
        @DefaultValue("365") int maxPdcDays,
        @DefaultValue("true") boolean countPdcBeforeClearance,
        @DefaultValue("200") int maxAllocations) {

    public SupplierPaymentProperties {
        chequeModeCodes = chequeModeCodes == null ? List.of() : List.copyOf(chequeModeCodes);
        if (maxFutureDays < 0 || maxFutureDays > 365) {
            throw new IllegalArgumentException("meno.payment.max-future-days must be 0 to 365");
        }
        if (maxPdcDays < 1 || maxPdcDays > 1100) {
            throw new IllegalArgumentException("meno.payment.max-pdc-days must be 1 to 1100");
        }
        if (maxAllocations < 1 || maxAllocations > 1000) {
            throw new IllegalArgumentException("meno.payment.max-allocations must be 1 to 1000");
        }
    }
}

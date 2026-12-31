package com.setupsworks.marunthagam.modules.compliance.api;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * The "no prescription, no sale" check for counter billing (POS-06, CMP-03), the prescription twin of
 * {@code party.api.CreditGate}. Posting a sale MUST call {@link #enforce} inside its own transaction before it writes
 * anything; the Prescription-linked billing screen calls {@link #check} to show the cashier what is missing first.
 *
 * <p>A medicine needs a prescription when the pharmacy recorded the prescription flag on it, or recorded that its drug
 * schedule requires one. A medicine whose rule is not confirmed (null) is never blocked: it is returned in
 * {@link Decision#unconfirmed()} so the screen can warn, because no rule is invented. A prescription satisfies the gate
 * when it exists in this business, belongs to the billing branch, is not already linked to another sale and, only while
 * the business switched the validity setting on, is not older than the configured days. Tenant is always the signed-in
 * one. No permission is checked here: the caller is a billing or posting service that did it.
 */
public interface PrescriptionGate {

    /** A medicine in the bill that needs a prescription. */
    record Requirement(UUID itemId, String itemName, String scheduleCode) {
    }

    /**
     * {@code required}: at least one medicine needs a prescription. {@code satisfied}: nothing is needed, or the
     * prescription given meets every rule. {@code problemCode} is the error code {@link #enforce} would answer with
     * (null when satisfied). {@code unconfirmed}: restricted medicines whose prescription rule is not recorded.
     */
    record Decision(boolean required, boolean satisfied, String problemCode, String problem,
            List<Requirement> requirements, List<Requirement> unconfirmed, Integer validityDays) {
    }

    /** Never throws for a rule failure: the answer says what is wrong. */
    Decision check(UUID branchId, Collection<UUID> itemIds, UUID prescriptionId, UUID invoiceId);

    /** 422 with the decision's {@code problemCode} when the sale may not go ahead; nothing otherwise. */
    void enforce(UUID branchId, Collection<UUID> itemIds, UUID prescriptionId, UUID invoiceId);
}

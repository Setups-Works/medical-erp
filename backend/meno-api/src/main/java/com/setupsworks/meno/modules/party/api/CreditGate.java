package com.setupsworks.meno.modules.party.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * The credit-limit rule at billing (PTY-07, CALCULATIONS.md section 14) for the sales invoice posting, with the
 * manager's override (credit.override.grant). The posting works out the customer's {@code outstanding} and any
 * {@code unposted} held / ordered value from its own data, then asks here inside its own transaction, so an override
 * is used up atomically with the invoice (and given back if the invoice fails).
 * <p>
 * An override only lifts the credit-limit rule: overdue invoices (setting {@code credit.block_on_overdue}), stock,
 * prescriptions, licences and every other rule are the posting's to check and an override never touches them. No
 * permission check here: the caller is the posting, which checks the billing permission.
 */
public interface CreditGate {

    /**
     * {@code limit} is the customer's own limit, else their customer group's (PTY-12); null when neither is set (then {@code allowed} is true, nothing is checked).
     * {@code overrideUsed}: the bill was over the limit and an active override covered it (now used up).
     * {@code exposure} = outstanding + unposted + this bill, 2 places.
     */
    record Decision(boolean allowed, boolean overrideUsed, BigDecimal exposure, BigDecimal limit) {
    }

    /** What the screen and the posting may show: the customer's live override, if any. */
    record ActiveOverride(UUID id, BigDecimal amount, Instant validUntil, String reason) {
    }

    /**
     * Checks the bill against the customer's limit. Over the limit with an active override of at least {@code bill}
     * rupees: the override is consumed (single use, recorded against {@code documentId}) and the bill is allowed.
     * Over the limit without one: not allowed, nothing changes. A supplier, doctor, unknown or another tenant's id is
     * treated as having no limit.
     */
    Decision enforce(UUID tenantId, UUID customerId, BigDecimal outstanding, BigDecimal unposted, BigDecimal bill,
            UUID documentId);

    /** The customer's override that can still be used now (database clock), empty when none. */
    Optional<ActiveOverride> activeOverride(UUID tenantId, UUID customerId);
}

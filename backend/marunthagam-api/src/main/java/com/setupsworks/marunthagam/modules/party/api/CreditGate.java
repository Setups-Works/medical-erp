package com.setupsworks.marunthagam.modules.party.api;

import java.util.List;
import com.setupsworks.marunthagam.common.money.CreditRules;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * The credit rules at billing (PTY-07, PTY-34, CALCULATIONS.md section 14) with the manager's override
 * (credit.override.grant): the value limit, overdue bills when the setting {@code credit.block_on_overdue} is on, the
 * number of open bills and the age of the oldest one. The posting asks inside its own transaction, so an override is
 * used up atomically with the bill (and given back if the bill fails). An override covers the credit rules only, never
 * stock, prescriptions or licences. A bill of zero checks nothing. No permission check: the caller is the posting.
 */
public interface CreditGate {

    /**
     * {@code limit} is the customer's own limit, else their customer group's (PTY-12); null when neither is set (then {@code allowed} is true, nothing is checked).
     * {@code overrideUsed}: the bill was over the limit and an active override covered it (now used up).
     * {@code exposure} = outstanding + unposted + this bill, 2 places.
     */
    record Decision(boolean allowed, boolean overrideUsed, BigDecimal exposure, BigDecimal limit,
            List<CreditRules.Breach> breaches) {

        /** Plain words for a refused bill. */
        public String refusal(String customerName) {
            if (breaches.equals(List.of(CreditRules.Breach.LIMIT))) {
                return "This takes " + customerName + " over their credit limit.";
            }
            return customerName + " is " + String.join(", ", breaches.stream().map(CreditRules.Breach::words).toList())
                    + ".";
        }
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

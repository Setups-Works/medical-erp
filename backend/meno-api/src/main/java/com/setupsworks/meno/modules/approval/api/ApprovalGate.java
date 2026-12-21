package com.setupsworks.meno.modules.approval.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * The question a module asks before it acts on a document: "does this need someone's approval, and has it been given?"
 * (PLT-19). Runs for the current tenant. A request is made in its own transaction, so it survives the caller refusing the
 * action while it waits. The caller checks its own permission; approvers are told through the notification centre.
 */
public interface ApprovalGate {

    enum Outcome { NOT_REQUIRED, APPROVED, PENDING }

    /** {@code requestId} is null when nothing was required. */
    record Result(Outcome outcome, UUID requestId) {
    }

    /**
     * @param type     an approval_type code (PURCHASE)
     * @param entityNo the document's own number, for the approver
     * @param amount   the value the rule's threshold is compared with (strictly above needs approval)
     * @param summary  one line for the approver, 1 to 200 characters
     */
    Result check(String type, UUID entityId, String entityNo, UUID branchId, BigDecimal amount, String summary, UUID requestedBy);

    /**
     * Asks for an approval that has no value rule (DISCOUNT): made whenever the caller meets its own limit. Returns the live
     * request of that entity if one exists (its {@code amount} is kept as the highest value asked), else makes one.
     */
    Result request(String type, UUID entityId, String entityNo, UUID branchId, BigDecimal amount, String summary, UUID requestedBy);

    /** True when the entity has an APPROVED request whose value is at least {@code atLeast}. */
    boolean approved(String type, UUID entityId, BigDecimal atLeast);
}

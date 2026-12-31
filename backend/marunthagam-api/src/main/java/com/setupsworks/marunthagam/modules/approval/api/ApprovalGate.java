package com.setupsworks.marunthagam.modules.approval.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * The question a module asks before it acts on a document: "does this need someone's approval, and has it been given?"
 * (PLT-19). Runs for the current tenant. A request is made in its own transaction, so it survives the caller refusing the
 * action while it waits. The caller checks its own permission; approvers are told through the notification centre.
 */
public interface ApprovalGate {

    /** The value above which a document of this type needs a second person; empty when the rule is off. For a counter that is cut off. */
    java.util.Optional<BigDecimal> approvalAbove(String type);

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

    /**
     * A second person for a sensitive setting (ADM-19). Call it inside the change's own transaction, after validating and before
     * saving. Returns when the business has not switched the rule on, or when this exact change was approved; the approval is then
     * used up with the caller's transaction. Otherwise the change is sent for approval (kept although the caller rolls back) and
     * 409 APPROVAL_SETTING_REQUIRED is thrown: the person saves the same change again once it is approved.
     *
     * @param type    a SETTING_ approval_type code
     * @param change  everything that identifies the change, the version it starts from included; only a hash is kept, but never
     *                pass a secret or an account number (pass a keyed fingerprint)
     * @param summary one line for the approver
     */
    void requireSecondPerson(String type, String change, String summary);
    /** Like {@link #request} for a request about another record: {@code subjectId} is the party or document it concerns (a customer for a credit override); stored on the request. */
    Result requestFor(String type, UUID entityId, UUID subjectId, String entityNo, UUID branchId, BigDecimal amount, String summary, UUID requestedBy);

    /** True when a request of this type about this subject is waiting (PENDING). */
    boolean pendingFor(String type, UUID subjectId);

    /**
     * The module decided the entity itself (the stock adjustment page): closes its waiting request with the same outcome, in the caller's transaction. Does nothing when there is none or it is
     * already decided, which is also how the inbox's own decisions avoid deciding twice. {@code status} is APPROVED, REJECTED or CANCELLED.
     */
    void resolve(String type, UUID entityId, String status, UUID by, String note);

    /** True when the entity has an APPROVED request whose value is at least {@code atLeast}. */
    boolean approved(String type, UUID entityId, BigDecimal atLeast);

    /**
     * The document changed, so what was asked or approved no longer describes it: cancels its pending or approved, not yet
     * used, request. Does nothing when there is none. Call it inside the change's own transaction.
     */
    void withdraw(String type, UUID entityId, UUID by);
}

package com.setupsworks.marunthagam.modules.approval.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What a module does when the inbox decides one of its requests (PLT-19): the module that asked registers a bean of this interface for its approval type, and the inbox calls it in the
 * deciding transaction, as the deciding person, so the effect (the stock moves, the override is granted) and the decision stand or fall together. A refusal from the handler (a permission or a rule
 * of that module) cancels the decision and is shown to the approver.
 */
public interface ApprovalHandler {

    /** What the request was, as the handler needs it. {@code subjectId} is the party or document it is about (null when none). */
    record Request(UUID id, UUID entityId, UUID subjectId, BigDecimal amount, String summary, UUID requestedBy, String note) {
    }

    /** The approval_type code this handler is for. */
    String type();

    void approved(Request request);

    default void rejected(Request request) {
    }

    default void cancelled(Request request) {
    }
}

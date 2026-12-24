package com.setupsworks.marunthagam.modules.notification.api;

import java.util.UUID;

/** What a business's messages must carry, or whether they may leave at all. Every bean is consulted. */
public interface OutboundPolicy {

    /** True stops email, SMS and WhatsApp for this business (a practice copy, PLT-38). */
    default boolean blocked(UUID tenantId) {
        return false;
    }

    /** Text added under an email, or an empty string (ADM-20). */
    default String emailFooter(UUID tenantId) {
        return "";
    }
}

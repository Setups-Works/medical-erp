package com.setupsworks.marunthagam.modules.notification.api;

import java.util.UUID;

/** Who a business's emails come from and where an answer goes: /admin/notifications/email, else the business name. */
public interface EmailIdentity {

    /** Either may be null: Marunthagam's own name, and no address to answer to. */
    record Identity(String senderName, String replyTo) {
    }

    Identity of(UUID tenantId);
}

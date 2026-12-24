package com.setupsworks.marunthagam.modules.notification.api;

import java.util.UUID;

/**
 * A customer wrote to the business's WhatsApp number. Published inside the webhook's transaction, under the business's tenant.
 * {@code mediaId} is set for a picture or document.
 */
public record WhatsAppMessageReceived(UUID tenantId, String messageId, String from, String name, String text, String mediaId) {
}

package com.setupsworks.marunthagam.modules.notification.api;

/** A picture or document a customer sent on WhatsApp, fetched with the business's own connection. */
public interface WhatsAppMedia {

    record Media(String contentType, byte[] bytes) {
    }

    /** 422 when no connection is set up, 502 when WhatsApp does not give the file. */
    Media fetch(String mediaId, long maxBytes);
}

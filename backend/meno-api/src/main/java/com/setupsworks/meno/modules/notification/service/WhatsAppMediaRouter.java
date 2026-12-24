package com.setupsworks.meno.modules.notification.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.notification.api.WhatsAppMedia;
import com.setupsworks.meno.security.TenantContext;

/** Fetches a customer's attachment from whichever way it arrived. */
@Component
class WhatsAppMediaRouter implements WhatsAppMedia {

    private final WhatsAppCloudService cloud;
    private final WhatsAppLinkedDeviceService linked;

    WhatsAppMediaRouter(WhatsAppCloudService cloud, WhatsAppLinkedDeviceService linked) {
        this.cloud = cloud;
        this.linked = linked;
    }

    @Override
    public Media fetch(String mediaId, long maxBytes) {
        if (!mediaId.startsWith(WhatsAppLinkedDeviceService.MEDIA_PREFIX)) {
            return cloud.fetch(mediaId, maxBytes);
        }
        var device = linked.device(TenantContext.requireTenantId()).orElseThrow(() -> new MenoException(
                HttpStatus.UNPROCESSABLE_ENTITY, "WHATSAPP_NOT_CONNECTED", "Connect WhatsApp first."));
        return linked.gateway().media(device.id(), mediaId.substring(WhatsAppLinkedDeviceService.MEDIA_PREFIX.length()), maxBytes);
    }
}

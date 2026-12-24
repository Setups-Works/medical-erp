package com.setupsworks.marunthagam.modules.channels.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore.Secret;
import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/** Sealing of customer details and channel keys. */
@Component
@EnableConfigurationProperties(ChannelProperties.class)
class OnlineContext {

    private final SensitiveFieldCipher cipher;
    private final JsonMapper json;

    OnlineContext(SensitiveFieldCipher cipher, JsonMapper json) {
        this.cipher = cipher;
        this.json = json;
    }

    Secret seal(UUID tenantId, UUID recordId, String text) {
        var sealed = cipher.seal(tenantId, recordId, text);
        return new Secret(sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId());
    }

    String open(UUID tenantId, UUID recordId, Secret s) {
        return cipher.open(tenantId, recordId, s.cipher(), s.nonce(), s.wrappedKey(), s.keyId());
    }

    Secret seal(UUID tenantId, UUID orderId, Details details) {
        return seal(tenantId, orderId, json.writeValueAsString(details));
    }

    Details details(UUID tenantId, UUID orderId, Secret s) {
        return json.readValue(open(tenantId, orderId, s), Details.class);
    }
}

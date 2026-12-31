package com.setupsworks.marunthagam.modules.developer.service;

import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.crypto.VaultRewrap;
import com.setupsworks.marunthagam.common.crypto.VaultTask;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Signing secrets of webhooks take part in key rotation like every other sealed field. */
@Component
class WebhookVaultTask implements VaultTask {

    private static final String TABLE = "webhook_endpoint";

    private final NamedParameterJdbcTemplate jdbc;
    private final SensitiveFieldCipher cipher;

    WebhookVaultTask(NamedParameterJdbcTemplate jdbc, SensitiveFieldCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    @Override
    public String vault() {
        return "WEBHOOK";
    }

    @Override
    public String label() {
        return "Webhook signing secrets";
    }

    @Override
    public boolean ready() {
        return cipher.ready();
    }

    @Override
    public String activeKeyId() {
        return cipher.activeKeyId();
    }

    @Override
    public long stale(UUID tenantId) {
        return cipher.ready() ? VaultRewrap.stale(jdbc, tenantId, TABLE, "wrapping_key_id", "wrapped_data_key",
                cipher.activeKeyId()) : 0;
    }

    @Override
    public long rotate(UUID tenantId) {
        return VaultRewrap.rewrap(jdbc, tenantId, TABLE, "id", "id", "wrapping_key_id", "wrapped_data_key",
                cipher.activeKeyId(), cipher::rewrap);
    }
}

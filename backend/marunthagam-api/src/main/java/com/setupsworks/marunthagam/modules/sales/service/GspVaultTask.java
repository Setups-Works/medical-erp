package com.setupsworks.marunthagam.modules.sales.service;

import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.crypto.VaultRewrap;
import com.setupsworks.marunthagam.common.crypto.VaultTask;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Key rotation for the GST provider keys. */
@Component
class GspVaultTask implements VaultTask {

    private static final String TABLE = "gsp_connection";

    private final NamedParameterJdbcTemplate jdbc;
    private final SensitiveFieldCipher cipher;

    GspVaultTask(NamedParameterJdbcTemplate jdbc, SensitiveFieldCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    @Override
    public String vault() {
        return "GSP";
    }

    @Override
    public String label() {
        return "GST provider keys";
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
        return cipher.ready() ? VaultRewrap.stale(jdbc, tenantId, TABLE, "wrapping_key_id", "wrapped_data_key", cipher.activeKeyId()) : 0;
    }

    @Override
    public long rotate(UUID tenantId) {
        return VaultRewrap.rewrap(jdbc, tenantId, TABLE, "tenant_id", "tenant_id", "wrapping_key_id", "wrapped_data_key", cipher.activeKeyId(), cipher::rewrap);
    }
}

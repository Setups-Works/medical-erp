package com.setupsworks.marunthagam.modules.accounting.service;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.crypto.VaultRewrap;
import com.setupsworks.marunthagam.common.crypto.VaultTask;

/** Zoho sign-in details take part in key rotation like every other sealed field. */
@Component
class AccountingVaultTask implements VaultTask {

    private final NamedParameterJdbcTemplate jdbc;
    private final SensitiveFieldCipher cipher;

    AccountingVaultTask(NamedParameterJdbcTemplate jdbc, SensitiveFieldCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    @Override
    public String vault() {
        return "ACCOUNTING";
    }

    @Override
    public String label() {
        return "Accounting connection secrets";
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
        return cipher.ready() ? VaultRewrap.stale(jdbc, tenantId, "zoho_connection", "wrapping_key_id",
                "wrapped_data_key", cipher.activeKeyId()) : 0;
    }

    @Override
    public long rotate(UUID tenantId) {
        return VaultRewrap.rewrap(jdbc, tenantId, "zoho_connection", "id", "id", "wrapping_key_id", "wrapped_data_key",
                cipher.activeKeyId(), cipher::rewrap);
    }
}

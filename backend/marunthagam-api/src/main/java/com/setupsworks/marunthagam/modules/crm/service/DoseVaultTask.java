package com.setupsworks.marunthagam.modules.crm.service;

import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.crypto.VaultRewrap;
import com.setupsworks.marunthagam.common.crypto.VaultTask;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** The sealed medicine names of dose reminders take part in the key rotation on the security page (PLT-36). */
@Component
class DoseVaultTask implements VaultTask {

    private final SensitiveFieldCipher cipher;
    private final NamedParameterJdbcTemplate jdbc;

    DoseVaultTask(SensitiveFieldCipher cipher, NamedParameterJdbcTemplate jdbc) {
        this.cipher = cipher;
        this.jdbc = jdbc;
    }

    @Override
    public String vault() {
        return "DOSE_PLAN";
    }

    @Override
    public String label() {
        return "Medicines in dose reminders";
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
        return VaultRewrap.stale(jdbc, tenantId, "crm_dose_plan", "medicine_key_id", "medicine_wrapped_key", cipher.activeKeyId());
    }

    @Override
    public long rotate(UUID tenantId) {
        return cipher.ready() ? VaultRewrap.rewrap(jdbc, tenantId, "crm_dose_plan", "id", "id", "medicine_key_id", "medicine_wrapped_key", cipher.activeKeyId(), cipher::rewrap) : 0;
    }
}

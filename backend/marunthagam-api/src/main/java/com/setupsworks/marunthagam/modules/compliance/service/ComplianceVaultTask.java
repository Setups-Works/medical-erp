package com.setupsworks.marunthagam.modules.compliance.service;

import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.VaultRewrap;
import com.setupsworks.marunthagam.common.crypto.VaultTask;
import com.setupsworks.marunthagam.modules.compliance.domain.PatientVaultCipher;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** The patient vault for the security policies page (PLT-36): prescriptions (patient name and address), their attachments and customer health profiles. */
@Component
class ComplianceVaultTask implements VaultTask {

    private final PatientVaultCipher cipher;
    private final NamedParameterJdbcTemplate jdbc;

    ComplianceVaultTask(PatientVaultCipher cipher, NamedParameterJdbcTemplate jdbc) {
        this.cipher = cipher;
        this.jdbc = jdbc;
    }

    @Override
    public String vault() {
        return "COMPLIANCE";
    }

    @Override
    public String label() {
        return "Patient names, addresses, prescriptions and health data";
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
        String k = cipher.activeKeyId();
        return VaultRewrap.stale(jdbc, tenantId, "prescription", "wrapping_key_id", "wrapped_data_key", k) + VaultRewrap.stale(jdbc, tenantId, "prescription", "patient_address_key_id", "patient_address_wrapped_key", k)
                + VaultRewrap.stale(jdbc, tenantId, "prescription_attachment", "wrapping_key_id", "wrapped_data_key", k) + VaultRewrap.stale(jdbc, tenantId, "customer_health", "wrapping_key_id", "wrapped_data_key", k);
    }

    @Override
    public long rotate(UUID tenantId) {
        if (!cipher.ready()) {
            return 0;
        }
        String k = cipher.activeKeyId();
        return VaultRewrap.rewrap(jdbc, tenantId, "prescription", "id", "id", "wrapping_key_id", "wrapped_data_key", k, cipher::rewrap)
                + VaultRewrap.rewrap(jdbc, tenantId, "prescription", "id", "id", "patient_address_key_id", "patient_address_wrapped_key", k, cipher::rewrap)
                + VaultRewrap.rewrap(jdbc, tenantId, "prescription_attachment", "id", "id", "wrapping_key_id", "wrapped_data_key", k, cipher::rewrap)
                + VaultRewrap.rewrap(jdbc, tenantId, "customer_health", "id", "id", "wrapping_key_id", "wrapped_data_key", k, cipher::rewrap);
    }
}

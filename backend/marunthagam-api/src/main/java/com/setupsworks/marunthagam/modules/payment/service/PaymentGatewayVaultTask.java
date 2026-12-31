package com.setupsworks.marunthagam.modules.payment.service;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.crypto.VaultRewrap;
import com.setupsworks.marunthagam.common.crypto.VaultTask;

/** Payment provider secrets take part in key rotation like every other sealed field. */
@Component
class PaymentGatewayVaultTask implements VaultTask {

    private final NamedParameterJdbcTemplate jdbc;
    private final SensitiveFieldCipher cipher;

    PaymentGatewayVaultTask(NamedParameterJdbcTemplate jdbc, SensitiveFieldCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    @Override
    public String vault() {
        return "PAYMENT_GATEWAY";
    }

    @Override
    public String label() {
        return "Payment provider keys";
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
        return cipher.ready() ? VaultRewrap.stale(jdbc, tenantId, "payment_gateway_connection", "wrapping_key_id",
                "wrapped_data_key", cipher.activeKeyId())
                + VaultRewrap.stale(jdbc, tenantId, "payment_gateway_webhook", "wrapping_key_id", "wrapped_data_key",
                        cipher.activeKeyId()) : 0;
    }

    @Override
    public long rotate(UUID tenantId) {
        return VaultRewrap.rewrap(jdbc, tenantId, "payment_gateway_connection", "id", "id", "wrapping_key_id",
                "wrapped_data_key", cipher.activeKeyId(), cipher::rewrap)
                + VaultRewrap.rewrap(jdbc, tenantId, "payment_gateway_webhook", "id", "id", "wrapping_key_id",
                        "wrapped_data_key", cipher.activeKeyId(), cipher::rewrap);
    }
}

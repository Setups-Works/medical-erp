package com.setupsworks.marunthagam.modules.channels.service;

import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.crypto.VaultRewrap;
import com.setupsworks.marunthagam.common.crypto.VaultTask;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Key rotation for the customer details of online orders. */
@Component
class ChannelsVaultTask implements VaultTask {

    private static final String[] TABLES = { "online_order" };

    private final NamedParameterJdbcTemplate jdbc;
    private final SensitiveFieldCipher cipher;

    ChannelsVaultTask(NamedParameterJdbcTemplate jdbc, SensitiveFieldCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    @Override
    public String vault() {
        return "ONLINE_ORDERS";
    }

    @Override
    public String label() {
        return "Customer details of online orders";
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
        long total = 0;
        for (String table : TABLES) {
            total += cipher.ready() ? VaultRewrap.stale(jdbc, tenantId, table, "wrapping_key_id", "wrapped_data_key", cipher.activeKeyId()) : 0;
        }
        return total;
    }

    @Override
    public long rotate(UUID tenantId) {
        long total = 0;
        for (String table : TABLES) {
            total += VaultRewrap.rewrap(jdbc, tenantId, table, "id", "id", "wrapping_key_id", "wrapped_data_key", cipher.activeKeyId(), cipher::rewrap);
        }
        return total;
    }
}

package com.setupsworks.marunthagam.common.crypto;

import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.common.exit.ErasureTask;

/**
 * SEC-03 crypto-shredding when a business leaves: destroys its data keys, last, and only when nothing the law makes it
 * keep is still sealed under them. Destroying a key cannot be undone, so it is off until
 * {@code meno.security.vault.shred-on-exit=true}.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
class TenantKeyShredTask implements ErasureTask {

    private final JdbcTemplate jdbc;
    private final boolean shred;

    TenantKeyShredTask(JdbcTemplate jdbc, @Value("${meno.security.vault.shred-on-exit:false}") boolean shred) {
        this.jdbc = jdbc;
        this.shred = shred;
    }

    @Override
    public String code() {
        return "DATA_KEYS";
    }

    @Override
    public String label() {
        return "Encryption keys";
    }

    @Override
    public boolean erases() {
        return shred;
    }

    @Override
    public long erase(UUID tenantId) {
        if (!shred || sealedRecords(tenantId) > 0) {
            return 0;
        }
        return jdbc.update("""
                update tenant_data_key set wrapped_key = null, destroyed_at = now()
                 where tenant_id = ? and wrapped_key is not null""", tenantId);
    }

    private long sealedRecords(UUID tenantId) {
        long total = 0;
        for (String[] column : new String[][] { { "prescription", "wrapping_key_id" },
                { "prescription", "patient_address_key_id" }, { "prescription_attachment", "wrapping_key_id" },
                { "customer_health", "wrapping_key_id" }, { "party", "pan_key_id" }, { "bank_account", "key_id" },
                { "party_bank_account", "key_id" }, { "party_bank_change", "key_id" } }) {
            // Fixed table and column names, never input.
            total += jdbc.queryForObject("select count(*) from " + column[0] + " where tenant_id = ? and " + column[1]
                    + " like 'tk:%'", Long.class, tenantId);
        }
        return total;
    }

    @Override
    public List<Retained> retained(UUID tenantId) {
        return List.of();
    }
}

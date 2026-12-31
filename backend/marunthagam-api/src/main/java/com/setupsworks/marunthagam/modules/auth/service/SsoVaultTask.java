package com.setupsworks.marunthagam.modules.auth.service;

import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.crypto.VaultTask;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** The identity provider's client secret takes part in key rotation like every other sealed field. */
@Component
class SsoVaultTask implements VaultTask {

    private final JdbcTemplate jdbc;
    private final SensitiveFieldCipher cipher;

    SsoVaultTask(JdbcTemplate jdbc, SensitiveFieldCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    @Override
    public String vault() {
        return "SSO";
    }

    @Override
    public String label() {
        return "Single sign-on client secrets";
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
        return cipher.ready() ? jdbc.queryForObject("select count(*) from sso_config where tenant_id = ? and secret_key_id is not null and secret_key_id <> ?", Long.class, tenantId,
                cipher.activeKeyId()) : 0;
    }

    @Override
    public long rotate(UUID tenantId) {
        long moved = 0;
        for (var row : jdbc.query("select secret_key, secret_key_id from sso_config where tenant_id = ? and secret_key_id is not null and secret_key_id <> ?",
                (rs, i) -> new Object[] { rs.getBytes(1), rs.getString(2) }, tenantId, cipher.activeKeyId())) {
            moved += jdbc.update("update sso_config set secret_key = ?, secret_key_id = ? where tenant_id = ?",
                    cipher.rewrap(tenantId, tenantId, (byte[]) row[0], (String) row[1]), cipher.activeKeyId(), tenantId);
        }
        return moved;
    }
}

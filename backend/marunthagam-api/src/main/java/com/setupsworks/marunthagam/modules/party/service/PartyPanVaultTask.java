package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.crypto.VaultRewrap;
import com.setupsworks.marunthagam.common.crypto.VaultTask;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The PAN vault for the security policies page (PLT-36): customers' and suppliers' PAN. Rotating seals every PAN still kept as plain text (those saved before a key was set) and then moves the sealed ones under the
 * active key. A company's own PAN is not sealed: the database ties it to the GSTIN it is part of (a public number); it is only masked.
 */
@Component
class PartyPanVaultTask implements VaultTask {

    private final SensitiveFieldCipher cipher;
    private final NamedParameterJdbcTemplate jdbc;

    PartyPanVaultTask(SensitiveFieldCipher cipher, NamedParameterJdbcTemplate jdbc) {
        this.cipher = cipher;
        this.jdbc = jdbc;
    }

    @Override
    public String vault() {
        return "PARTY_PAN";
    }

    @Override
    public String label() {
        return "PAN of customers and suppliers";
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
        long plain = jdbc.queryForObject("select count(*) from party where tenant_id = :t and pan is not null and pan_ciphertext is null", new MapSqlParameterSource("t", tenantId), Long.class);
        return plain + (cipher.ready() ? VaultRewrap.stale(jdbc, tenantId, "party", "pan_key_id", "pan_wrapped_key", cipher.activeKeyId()) : 0);
    }

    @Override
    public long rotate(UUID tenantId) {
        if (!cipher.ready()) {
            return 0;
        }
        record Plain(UUID id, String pan) {
        }
        List<Plain> plain = jdbc.query("select id, pan from party where tenant_id = :t and pan is not null and pan_ciphertext is null", new MapSqlParameterSource("t", tenantId), (rs, n) -> new Plain(rs.getObject("id", UUID.class), rs.getString("pan")));
        long moved = 0;
        for (Plain p : plain) {
            var sealed = cipher.seal(tenantId, p.id(), p.pan());
            moved += jdbc.update("update party set pan = null, pan_ciphertext = :c, pan_nonce = :n, pan_wrapped_key = :w, pan_key_id = :k, pan_last4 = :l where tenant_id = :t and id = :id and pan = :pan and pan_ciphertext is null",
                    new MapSqlParameterSource("c", sealed.ciphertext()).addValue("n", sealed.nonce()).addValue("w", sealed.wrappedKey()).addValue("k", sealed.keyId()).addValue("l", p.pan().substring(p.pan().length() - 4)).addValue("t", tenantId).addValue("id", p.id()).addValue("pan", p.pan()));
        }
        return moved + VaultRewrap.rewrap(jdbc, tenantId, "party", "id", "id", "pan_key_id", "pan_wrapped_key", cipher.activeKeyId(), cipher::rewrap);
    }
}

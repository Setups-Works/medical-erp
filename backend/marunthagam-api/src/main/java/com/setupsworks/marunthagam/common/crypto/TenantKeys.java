package com.setupsworks.marunthagam.common.crypto;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.security.TenantContext;

/**
 * SEC-03: the per-business layer of envelope encryption. A record's data key is wrapped by the business's key, and that
 * key is wrapped by the master key from the keyring (which the deployment fills from Azure Key Vault). A stored key id
 * starting {@value #PREFIX} says a row uses this layer; other rows keep working as before. Off until
 * {@code meno.security.vault.per-tenant=true}; existing rows move over when the business rotates its keys. Turning it
 * off again still reads everything.
 */
@Component
public class TenantKeys {

    static final String PREFIX = "tk:";
    /** For code and tests that use a cipher without a database. */
    public static final TenantKeys OFF = new TenantKeys(null, false);

    private static final int NONCE_BYTES = 12;

    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public TenantKeys(JdbcTemplate jdbc, @Value("${meno.security.vault.per-tenant:false}") boolean enabled) {
        this.jdbc = jdbc;
        this.enabled = enabled;
    }

    /** The key id new rows of this business are sealed with. */
    public String activeId(String masterId, UUID tenantId) {
        return enabled && tenantId != null && !masterId.isEmpty() ? PREFIX + masterId : masterId;
    }

    /**
     * The key that wraps data keys for this stored key id, or null when it cannot be had (unknown master key, or the
     * business key is destroyed). {@code create} makes the business key on first use, so only pass it when writing.
     */
    public byte[] key(String purpose, Map<String, byte[]> masters, String keyId, UUID tenantId, boolean create) {
        if (keyId == null || !keyId.startsWith(PREFIX)) {
            return keyId == null ? null : masters.get(keyId);
        }
        String masterId = keyId.substring(PREFIX.length());
        byte[] master = masters.get(masterId);
        if (master == null || jdbc == null) {
            return null;
        }
        return inTenant(tenantId, () -> load(purpose, master, masterId, tenantId, create));
    }

    private byte[] load(String purpose, byte[] master, String masterId, UUID tenantId, boolean create) {
        byte[] aad = ("meno:tenant-key:" + tenantId + ":" + purpose + ":" + masterId).getBytes(StandardCharsets.UTF_8);
        try {
            if (create && jdbc.queryForObject("""
                    select count(*) from tenant_data_key
                     where tenant_id = ? and purpose = ? and master_key_id = ?""",
                    Long.class, tenantId, purpose, masterId) == 0) {
                byte[] fresh = bytes(32);
                byte[] nonce = bytes(NONCE_BYTES);
                ByteArrayOutputStream wrapped = new ByteArrayOutputStream();
                wrapped.writeBytes(nonce);
                wrapped.writeBytes(crypt(Cipher.ENCRYPT_MODE, master, nonce, aad, fresh));
                jdbc.update("""
                        insert into tenant_data_key (tenant_id, purpose, master_key_id, wrapped_key)
                        values (?, ?, ?, ?) on conflict do nothing""",
                        tenantId, purpose, masterId, wrapped.toByteArray());
            }
            byte[] stored = jdbc.query("""
                    select wrapped_key from tenant_data_key
                     where tenant_id = ? and purpose = ? and master_key_id = ?""",
                    rs -> rs.next() ? rs.getBytes(1) : null, tenantId, purpose, masterId);
            return stored == null ? null : crypt(Cipher.DECRYPT_MODE, master,
                    Arrays.copyOfRange(stored, 0, NONCE_BYTES), aad,
                    Arrays.copyOfRange(stored, NONCE_BYTES, stored.length));
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    private static <T> T inTenant(UUID tenantId, Supplier<T> work) {
        return TenantContext.tenantId().isPresent() ? work.get()
                : TenantContext.callAs(tenantId, null, work::get);
    }

    private byte[] bytes(int n) {
        byte[] b = new byte[n];
        random.nextBytes(b);
        return b;
    }

    private static byte[] crypt(int mode, byte[] key, byte[] nonce, byte[] aad, byte[] input)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(aad);
        return cipher.doFinal(input);
    }
}

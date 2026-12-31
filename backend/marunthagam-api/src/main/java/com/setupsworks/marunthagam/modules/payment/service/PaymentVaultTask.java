package com.setupsworks.marunthagam.modules.payment.service;

import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.VaultRewrap;
import com.setupsworks.marunthagam.common.crypto.VaultTask;
import com.setupsworks.marunthagam.modules.payment.domain.BankAccountCipher;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** The bank account vault for the security policies page (PLT-36): own accounts, supplier accounts and pending supplier changes. A pending change's seal is bound to the account it will become (target_account_id). */
@Component
class PaymentVaultTask implements VaultTask {

    private final BankAccountCipher cipher;
    private final NamedParameterJdbcTemplate jdbc;

    PaymentVaultTask(BankAccountCipher cipher, NamedParameterJdbcTemplate jdbc) {
        this.cipher = cipher;
        this.jdbc = jdbc;
    }

    @Override
    public String vault() {
        return "PAYMENT";
    }

    @Override
    public String label() {
        return "Bank account numbers";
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
        return VaultRewrap.stale(jdbc, tenantId, "bank_account", "key_id", "account_wrapped_key", k) + VaultRewrap.stale(jdbc, tenantId, "party_bank_account", "key_id", "account_wrapped_key", k)
                + VaultRewrap.stale(jdbc, tenantId, "party_bank_change", "key_id", "account_wrapped_key", k);
    }

    @Override
    public long rotate(UUID tenantId) {
        if (!cipher.ready()) {
            return 0;
        }
        String k = cipher.activeKeyId();
        return VaultRewrap.rewrap(jdbc, tenantId, "bank_account", "id", "id", "key_id", "account_wrapped_key", k, cipher::rewrap)
                + VaultRewrap.rewrap(jdbc, tenantId, "party_bank_account", "id", "id", "key_id", "account_wrapped_key", k, cipher::rewrap)
                + VaultRewrap.rewrap(jdbc, tenantId, "party_bank_change", "id", "target_account_id", "key_id", "account_wrapped_key", k, cipher::rewrap);
    }
}

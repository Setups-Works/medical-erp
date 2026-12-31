package com.setupsworks.marunthagam.modules.payment.domain;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Function;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;
import com.setupsworks.marunthagam.modules.payment.domain.BankAccountCipher.Sealed;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.DynamicUpdate;

/**
 * The business's own bank account (ADM-02). The number and IFSC never change. Only changed columns are written, so an
 * edit never puts back a wrapped key that key rotation has just replaced.
 */
@Entity
@Table(name = "bank_account")
@DynamicUpdate
public class BankAccount extends TenantScopedEntity {

    @Embedded
    private BankDetails details;

    @Embedded
    private Sealed number;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected BankAccount() {
    }

    /** {@code seal}: encrypts the number for this row's id, which the encryption is bound to. */
    public BankAccount(UUID tenantId, BankDetails details, Function<UUID, Sealed> seal, UUID by, Instant now) {
        super(tenantId, by, now);
        this.details = details;
        this.number = seal.apply(getId());
        this.active = true;
    }

    public void change(String holderName, boolean active, UUID by, Instant now) {
        this.details = details.withHolder(holderName);
        this.active = active;
        touched(by, now);
    }

    public BankDetails getDetails() {
        return details;
    }

    public Sealed getNumber() {
        return number;
    }

    public boolean isActive() {
        return active;
    }
}

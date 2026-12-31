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
 * A supplier's bank account (PTY-01). One per supplier is the primary, the one payments use. Only changed columns are
 * written, so an edit never puts back a wrapped key that key rotation has just replaced.
 */
@Entity
@Table(name = "party_bank_account")
@DynamicUpdate
public class SupplierBankAccount extends TenantScopedEntity {

    @Column(name = "party_id", nullable = false, updatable = false)
    private UUID supplierId;

    @Embedded
    private BankDetails details;

    @Embedded
    private Sealed number;

    @Column(name = "upi_id")
    private String upiId;

    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    protected SupplierBankAccount() {
    }

    /** {@code seal}: encrypts the number for this row's id, which the encryption is bound to. */
    public SupplierBankAccount(UUID tenantId, UUID supplierId, BankDetails details, Function<UUID, Sealed> seal,
            String upiId, boolean primary, UUID by, Instant now) {
        super(tenantId, by, now);
        this.supplierId = supplierId;
        this.details = details;
        this.number = seal.apply(getId());
        this.upiId = upiId;
        this.primary = primary;
    }

    /** An approved request becomes the account, under the id its number was sealed for. */
    public SupplierBankAccount(SupplierBankChange approved, UUID by, Instant now) {
        super(approved.getTargetAccountId(), approved.getTenantId(), by, now);
        this.supplierId = approved.getSupplierId();
        this.details = approved.getDetails();
        this.number = approved.getNumber();
        this.upiId = approved.getUpiId();
        this.primary = !approved.isExtra();
    }

    /** Another account on the same row. The id stays: the encryption is bound to it. */
    public void replace(BankDetails details, Sealed number, String upiId, UUID by, Instant now) {
        this.details = details;
        this.number = number;
        this.upiId = upiId;
        touched(by, now);
    }

    public void setPrimary(boolean primary, UUID by, Instant now) {
        this.primary = primary;
        touched(by, now);
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public BankDetails getDetails() {
        return details;
    }

    public String getUpiId() {
        return upiId;
    }

    public boolean isPrimary() {
        return primary;
    }
}

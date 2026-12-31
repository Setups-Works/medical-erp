package com.setupsworks.marunthagam.modules.accounting.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A voucher Zoho Books already has. */
@Entity
@Immutable
@Table(name = "zoho_synced_voucher")
public class ZohoSyncedVoucher {

    @Embeddable
    public record Key(@Column(name = "tenant_id") UUID tenantId, @Column(name = "voucher_id") UUID voucherId) {
    }

    @EmbeddedId
    private Key key;

    @Column(name = "zoho_journal_id", nullable = false)
    private String journalId;

    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt;

    protected ZohoSyncedVoucher() {
    }

    public Key getKey() {
        return key;
    }

    public String getJournalId() {
        return journalId;
    }

    public Instant getSyncedAt() {
        return syncedAt;
    }
}

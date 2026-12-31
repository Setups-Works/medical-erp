package com.setupsworks.marunthagam.modules.accounting.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A business's own rule: from a date on, one part of a document posts to this system ledger. Never changed. */
@Entity
@Table(name = "posting_rule")
public class PostingRule extends TenantScopedEntity {

    @Column(name = "event_code", nullable = false, updatable = false)
    private String event;

    @Column(name = "role_code", nullable = false, updatable = false)
    private String role;

    @Column(name = "ledger_system_code", nullable = false, updatable = false)
    private String ledgerCode;

    @Column(name = "effective_from", nullable = false, updatable = false)
    private LocalDate effectiveFrom;

    protected PostingRule() {
    }

    public PostingRule(UUID tenantId, String event, String role, String ledgerCode, LocalDate effectiveFrom, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.event = event;
        this.role = role;
        this.ledgerCode = ledgerCode;
        this.effectiveFrom = effectiveFrom;
    }

    /** A started rule is history and stays. */
    public boolean hasStarted(LocalDate today) {
        return !effectiveFrom.isAfter(today);
    }

    public String getEvent() {
        return event;
    }

    public String getRole() {
        return role;
    }

    public String getLedgerCode() {
        return ledgerCode;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }
}

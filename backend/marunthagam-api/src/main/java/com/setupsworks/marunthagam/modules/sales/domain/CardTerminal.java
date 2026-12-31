package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A card machine of a branch (ADM-02). Its branch never changes: bills already point at the machine there. */
@Entity
@Table(name = "card_terminal")
public class CardTerminal extends TenantScopedEntity {

    /** Checked by the service. */
    public record Details(String name, String provider, String terminalCode, boolean active) {
    }

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(nullable = false)
    private String name;

    private String provider;

    @Column(name = "terminal_code")
    private String terminalCode;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected CardTerminal() {
    }

    public CardTerminal(UUID tenantId, UUID branchId, Details d, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        put(d);
    }

    public void change(Details d, UUID by, Instant now) {
        touched(by, now);
        put(d);
    }

    public Details details() {
        return new Details(name, provider, terminalCode, active);
    }

    private void put(Details d) {
        this.name = d.name();
        this.provider = d.provider();
        this.terminalCode = d.terminalCode();
        this.active = d.active();
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getName() {
        return name;
    }

    public String getProvider() {
        return provider;
    }

    public String getTerminalCode() {
        return terminalCode;
    }

    public boolean isActive() {
        return active;
    }
}

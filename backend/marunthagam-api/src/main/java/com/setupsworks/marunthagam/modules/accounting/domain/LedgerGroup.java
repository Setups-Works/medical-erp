package com.setupsworks.marunthagam.modules.accounting.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A group of the chart of accounts. A system one can be renamed only; one of the business's own can also move or go. */
@Entity
@Table(name = "ledger_group")
public class LedgerGroup extends TenantScopedEntity {

    @Column(name = "system_code", updatable = false)
    private String systemCode;

    @Column(nullable = false)
    private String name;

    @Column(name = "parent_id")
    private UUID parentId;

    @Column(nullable = false, updatable = false)
    private String nature;

    @Column(name = "affects_gross_profit", nullable = false, updatable = false)
    private boolean affectsGrossProfit;

    @Column(name = "sort_order", nullable = false, updatable = false)
    private int sortOrder;

    protected LedgerGroup() {
    }

    private LedgerGroup(UUID tenantId, String name, UUID parentId, UUID by, Instant now) {
        super(tenantId, by, now);
        this.name = name;
        this.parentId = parentId;
    }

    public static LedgerGroup ofSystem(SystemLedgerGroup group, UUID tenantId, UUID parentId, UUID by, Instant now) {
        LedgerGroup made = new LedgerGroup(tenantId, group.getName(), parentId, by, now);
        made.systemCode = group.getCode();
        made.nature = group.getNature();
        made.affectsGrossProfit = group.isAffectsGrossProfit();
        made.sortOrder = group.getSortOrder();
        return made;
    }

    /** A sub-group of the business's own: it takes the nature of the group it sits under. */
    public static LedgerGroup under(LedgerGroup parent, String name, UUID by, Instant now) {
        LedgerGroup made = new LedgerGroup(parent.getTenantId(), name, parent.getId(), by, now);
        made.nature = parent.nature;
        made.affectsGrossProfit = parent.affectsGrossProfit;
        made.sortOrder = parent.sortOrder;
        return made;
    }

    public void rename(String newName, UUID by, Instant now) {
        this.name = newName;
        touched(by, now);
    }

    public void moveUnder(LedgerGroup parent, UUID by, Instant now) {
        this.parentId = parent.getId();
        touched(by, now);
    }

    /** Whether ledgers under both groups land in the same place of the final accounts. */
    public boolean reportsLike(LedgerGroup other) {
        return nature.equals(other.nature) && affectsGrossProfit == other.affectsGrossProfit;
    }

    public boolean isSystem() {
        return systemCode != null;
    }

    public String getSystemCode() {
        return systemCode;
    }

    public String getName() {
        return name;
    }

    public UUID getParentId() {
        return parentId;
    }

    public String getNature() {
        return nature;
    }

    public boolean isAffectsGrossProfit() {
        return affectsGrossProfit;
    }
}

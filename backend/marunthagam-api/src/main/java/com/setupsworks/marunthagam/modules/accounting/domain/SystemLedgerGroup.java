package com.setupsworks.marunthagam.modules.accounting.domain;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A group of the default chart of accounts. Only migrations write it. */
@Entity
@Immutable
@Table(name = "system_ledger_group")
public class SystemLedgerGroup {

    @Id
    @Column(name = "system_code")
    private String code;

    @Column(nullable = false)
    private String name;

    /** Null at the top; a parent always comes before its children in the sort order. */
    @Column(name = "parent_code")
    private String parentCode;

    @Column(nullable = false)
    private String nature;

    @Column(name = "affects_gross_profit", nullable = false)
    private boolean affectsGrossProfit;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected SystemLedgerGroup() {
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getParentCode() {
        return parentCode;
    }

    public String getNature() {
        return nature;
    }

    public boolean isAffectsGrossProfit() {
        return affectsGrossProfit;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}

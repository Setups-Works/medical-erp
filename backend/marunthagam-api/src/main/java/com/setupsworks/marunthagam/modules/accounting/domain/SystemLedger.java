package com.setupsworks.marunthagam.modules.accounting.domain;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A ledger every business gets. Only migrations write it. */
@Entity
@Immutable
@Table(name = "system_ledger")
public class SystemLedger {

    @Id
    @Column(name = "system_code")
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String kind;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    /** Null for a ledger that is made only when a posting needs it. */
    @Column(name = "group_code")
    private String groupCode;

    protected SystemLedger() {
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getKind() {
        return kind;
    }

    public String getGroupCode() {
        return groupCode;
    }
}

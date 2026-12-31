package com.setupsworks.marunthagam.modules.compliance.domain;

import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A person who saw the stock destroyed. */
@Entity
@Table(name = "stock_destruction_witness")
public class StockDestructionWitness {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "destruction_id", nullable = false, updatable = false)
    private StockDestruction destruction;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Column(name = "designation", updatable = false)
    private String designation;

    protected StockDestructionWitness() {
    }

    StockDestructionWitness(StockDestruction destruction, int lineNo, String name, String designation) {
        this.id = Uuids.v7();
        this.tenantId = destruction.getTenantId();
        this.destruction = destruction;
        this.lineNo = lineNo;
        this.name = name;
        this.designation = designation;
    }

    public String getName() {
        return name;
    }

    public String getDesignation() {
        return designation;
    }
}

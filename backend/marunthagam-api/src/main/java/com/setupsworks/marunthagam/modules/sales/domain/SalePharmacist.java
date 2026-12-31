package com.setupsworks.marunthagam.modules.sales.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A pharmacist the counter can name on a bill. Read only: the {@code compliance} module keeps it. */
@Entity
@Immutable
@Table(name = "pharmacist")
public class SalePharmacist {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    private String name;

    @Column(name = "reg_no")
    private String regNo;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "council_state")
    private String councilState;

    @Column(name = "branch_id")
    private UUID branchId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "is_active")
    private boolean active;

    protected SalePharmacist() {
    }

    /** One without a branch works at every branch. */
    public boolean worksAt(UUID branch) {
        return branchId == null || branchId.equals(branch);
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getRegNo() {
        return regNo;
    }

    public String getCouncilState() {
        return councilState;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getUserId() {
        return userId;
    }
}

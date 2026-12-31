package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** How much of a challan line is in a case. Written once. */
@Entity
@Table(name = "delivery_challan_parcel_line")
public class ChallanParcelLine {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parcel_id", nullable = false)
    private ChallanParcel parcel;

    @Column(name = "challan_id", nullable = false)
    private UUID challanId;

    @Column(name = "challan_line_no", nullable = false)
    private int lineNo;

    @Column(nullable = false)
    private BigDecimal qty;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by")
    private UUID createdBy;

    protected ChallanParcelLine() {
    }

    ChallanParcelLine(ChallanParcel parcel, ChallanParcel.Content content, UUID by) {
        this.id = Uuids.v7();
        this.tenantId = parcel.getTenantId();
        this.parcel = parcel;
        this.challanId = parcel.getChallanId();
        this.lineNo = content.lineNo();
        this.qty = content.qty();
        this.createdAt = parcel.getCreatedAt();
        this.createdBy = by;
    }

    public int getLineNo() {
        return lineNo;
    }

    public BigDecimal getQty() {
        return qty;
    }
}

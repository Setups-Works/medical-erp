package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;

/** One case of a packed challan (WHS-20). Setting the cases again replaces them all. */
@Entity
@Table(name = "delivery_challan_parcel")
public class ChallanParcel extends TenantScopedEntity {

    /** {@code lineNo}: the line of the challan. */
    public record Content(int lineNo, BigDecimal qty) {
    }

    @Column(name = "challan_id", nullable = false, updatable = false)
    private UUID challanId;

    @Column(name = "case_no", nullable = false, updatable = false)
    private int caseNo;

    @Column(name = "weight_kg", updatable = false)
    private BigDecimal weightKg;

    @Column(updatable = false)
    private String note;

    @OneToMany(mappedBy = "parcel", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    @BatchSize(size = 100)
    private List<ChallanParcelLine> lines = new ArrayList<>();

    protected ChallanParcel() {
    }

    public ChallanParcel(DeliveryChallan challan, int caseNo, BigDecimal weightKg, String note, List<Content> contents, UUID by, Instant now) {
        super(challan.getTenantId(), by, now);
        this.challanId = challan.getId();
        this.caseNo = caseNo;
        this.weightKg = weightKg;
        this.note = note;
        for (Content content : contents) {
            lines.add(new ChallanParcelLine(this, content, by));
        }
    }

    public UUID getChallanId() {
        return challanId;
    }

    public int getCaseNo() {
        return caseNo;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public String getNote() {
        return note;
    }

    public List<ChallanParcelLine> getLines() {
        return lines;
    }
}

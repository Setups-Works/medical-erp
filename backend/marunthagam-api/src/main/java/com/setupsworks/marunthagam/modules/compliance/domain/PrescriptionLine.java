package com.setupsworks.marunthagam.modules.compliance.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One supply on the register: drug, quantity, manufacturer, batch and expiry (Rule 65(3)). Never changed or deleted. */
@Entity
@Table(name = "prescription_line")
public class PrescriptionLine extends TenantScopedEntity {

    @Column(name = "prescription_id", nullable = false, updatable = false)
    private UUID prescriptionId;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "drug_name", nullable = false, updatable = false)
    private String drugName;

    @Column(nullable = false, updatable = false)
    private BigDecimal quantity;

    @Column(nullable = false, updatable = false)
    private String manufacturer;

    @Column(name = "batch_no", nullable = false, updatable = false)
    private String batchNo;

    @Column(name = "expiry_date", nullable = false, updatable = false)
    private LocalDate expiryDate;

    protected PrescriptionLine() {
    }

    /** What was supplied, already checked and tidied. */
    public record Supply(String drugName, BigDecimal quantity, String manufacturer, String batchNo, LocalDate expiryDate) {
    }

    public PrescriptionLine(UUID tenantId, UUID prescriptionId, int lineNo, Supply supply, UUID by, Instant now) {
        super(tenantId, by, now);
        this.prescriptionId = prescriptionId;
        this.lineNo = lineNo;
        this.drugName = supply.drugName();
        this.quantity = supply.quantity();
        this.manufacturer = supply.manufacturer();
        this.batchNo = supply.batchNo();
        this.expiryDate = supply.expiryDate();
    }

    public UUID getPrescriptionId() {
        return prescriptionId;
    }

    public int getLineNo() {
        return lineNo;
    }

    public String getDrugName() {
        return drugName;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public String getManufacturer() {
        return manufacturer;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }
}

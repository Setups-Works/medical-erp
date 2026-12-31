package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A captured prescription (CMP-01). The patient's name and address are sealed; everything else is plain. Not a
 * {@code TenantScopedEntity}: its version starts at 1, and callers send that number back in {@code If-Match}.
 */
@Entity
@Table(name = "prescription")
public class Prescription {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    /** The sale it is linked to, with that sale's own number; both null while it is not linked. */
    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "invoice_number_snapshot")
    private String invoiceNumber;

    @Column(name = "schedule_code", nullable = false, updatable = false)
    private String scheduleCode;

    @Column(name = "rx_number", updatable = false)
    private String rxNumber;

    @Column(name = "rx_date", updatable = false)
    private LocalDate rxDate;

    @Embedded
    @AttributeOverride(name = "ciphertext", column = @Column(name = "patient_ciphertext", nullable = false, updatable = false))
    @AttributeOverride(name = "nonce", column = @Column(name = "patient_nonce", nullable = false, updatable = false))
    @AttributeOverride(name = "wrappedKey", column = @Column(name = "wrapped_data_key", nullable = false))
    @AttributeOverride(name = "keyId", column = @Column(name = "wrapping_key_id", nullable = false))
    private SealedText patientName;

    /** Null when no address was given. */
    @Embedded
    @AttributeOverride(name = "ciphertext", column = @Column(name = "patient_address_ciphertext", updatable = false))
    @AttributeOverride(name = "nonce", column = @Column(name = "patient_address_nonce", updatable = false))
    @AttributeOverride(name = "wrappedKey", column = @Column(name = "patient_address_wrapped_key"))
    @AttributeOverride(name = "keyId", column = @Column(name = "patient_address_key_id"))
    private SealedText patientAddress;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "retention_years", updatable = false)
    private Integer retentionYears;

    @Column(name = "retention_source", updatable = false)
    private String retentionSource;

    @Column(name = "retention_start_date", updatable = false)
    private LocalDate retentionStartDate;

    @Column(name = "doctor_id", updatable = false)
    private UUID doctorId;

    /** The prescriber's name when it was captured. */
    @Column(name = "doctor_name_snapshot", updatable = false)
    private String doctorName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(nullable = false)
    private Long version;

    protected Prescription() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getInvoiceId() {
        return invoiceId;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public String getScheduleCode() {
        return scheduleCode;
    }

    public String getRxNumber() {
        return rxNumber;
    }

    public LocalDate getRxDate() {
        return rxDate;
    }

    public SealedText getPatientName() {
        return patientName;
    }

    public SealedText getPatientAddress() {
        return patientAddress;
    }

    public Integer getRetentionYears() {
        return retentionYears;
    }

    public String getRetentionSource() {
        return retentionSource;
    }

    public LocalDate getRetentionStartDate() {
        return retentionStartDate;
    }

    public UUID getDoctorId() {
        return doctorId;
    }

    public String getDoctorName() {
        return doctorName;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}

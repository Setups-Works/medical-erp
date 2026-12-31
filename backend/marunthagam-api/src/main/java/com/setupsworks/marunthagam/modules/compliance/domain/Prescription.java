package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/**
 * A captured prescription (CMP-01). The patient's name and address are sealed; everything else is plain. Not a
 * {@code TenantScopedEntity}: its version starts at 1, and callers send that number back in {@code If-Match}.
 */
@Entity
@Table(name = "prescription")
public class Prescription implements Persistable<UUID> {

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

    /** When a person linked it; null while not linked, and for a register entry the sale itself wrote. */
    @Column(name = "linked_at")
    private Instant linkedAt;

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

    /** Lets the database refuse a name that is empty or too long, which it can't see in the sealed text. */
    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "patient_name_length", nullable = false, updatable = false)
    private int patientNameLength;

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

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    /** Starts at 1 for a new record too: Hibernate keeps a number that is already there. */
    @Version
    @Column(nullable = false)
    private Long version = 1L;

    @Transient
    private boolean fresh;

    protected Prescription() {
    }

    /** What was typed, already checked and tidied, with the retention rule of the schedule copied in. */
    public record Particulars(UUID branchId, String scheduleCode, String rxNumber, LocalDate rxDate,
            Integer retentionYears, String retentionSource, LocalDate retentionStartDate) {
    }

    /** The sealed patient fields; {@code address} is null when none was given. */
    public record Patient(SealedText name, int nameLength, SealedText address) {
    }

    /** The sale it was captured for, both null when there is none. */
    public record Sale(UUID invoiceId, String invoiceNumber) {
    }

    /** The prescriber, both null when none was named. */
    public record Prescriber(UUID doctorId, String name) {
    }

    /** {@code id} is given because the patient fields are sealed for exactly this record. */
    public Prescription(UUID id, UUID tenantId, Particulars p, Patient patient, Sale sale, Prescriber prescriber,
            UUID by, Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.branchId = p.branchId();
        this.scheduleCode = p.scheduleCode();
        this.rxNumber = p.rxNumber();
        this.rxDate = p.rxDate();
        this.retentionYears = p.retentionYears();
        this.retentionSource = p.retentionSource();
        this.retentionStartDate = p.retentionStartDate();
        this.patientName = patient.name();
        this.patientNameLength = patient.nameLength();
        this.patientAddress = patient.address();
        this.invoiceId = sale.invoiceId();
        this.invoiceNumber = sale.invoiceNumber();
        this.doctorId = prescriber.doctorId();
        this.doctorName = prescriber.name();
        this.createdAt = now.truncatedTo(ChronoUnit.MICROS); // what PostgreSQL keeps
        this.createdBy = by;
        this.updatedAt = createdAt;
        this.updatedBy = by;
        this.fresh = true;
    }

    /** The key and version are always set, so Spring Data would otherwise look for the row before inserting it. */
    @Override
    public boolean isNew() {
        return fresh;
    }

    /** Links it to a sale; lock the row first ({@code findForUpdate}). */
    public void link(UUID saleId, String saleNumber, UUID by, Instant now) {
        this.invoiceId = saleId;
        this.invoiceNumber = saleNumber;
        this.linkedAt = now;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    /** Takes it off its sale; keep a {@link PrescriptionLinkRemoval} of the old link first. */
    public void unlink(UUID by, Instant now) {
        this.invoiceId = null;
        this.invoiceNumber = null;
        this.linkedAt = null;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public boolean isLinked() {
        return invoiceId != null;
    }

    @Override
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

    public Instant getLinkedAt() {
        return linkedAt;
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

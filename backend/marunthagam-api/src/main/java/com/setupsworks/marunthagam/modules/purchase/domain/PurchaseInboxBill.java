package com.setupsworks.marunthagam.modules.purchase.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A supplier's bill that came by email (PUR-21): one row per file, or one for an email without a file. */
@Entity
@Table(name = "purchase_inbox_bill")
public class PurchaseInboxBill extends TenantScopedEntity {

    /** A medicine whose rate differs from the last posted purchase; kept as JSON with the bill. */
    public record RateChange(UUID itemId, String itemName, String oldRate, String newRate) {
    }

    /** One reason, plain text in the JSON. Its own type: Hibernate would else treat every list of texts as JSON. */
    public record Reason(@JsonValue String text) {

        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        public Reason {
        }
    }

    /** Where the bill came from. {@code mailKey} and {@code partNo} tell a second delivery of the same email. */
    public record Origin(String mailKey, int partNo, String sender, String subject, String fileName) {
    }

    /** What reading the bill found. */
    public record Findings(UUID supplierId, String invoiceNo, LocalDate invoiceDate, List<RateChange> rateChanges) {
    }

    @Column(name = "mail_key", nullable = false, updatable = false)
    private String mailKey;

    @Column(name = "part_no", nullable = false, updatable = false)
    private int partNo;

    @Column(nullable = false, updatable = false)
    private String sender;

    @Column(updatable = false)
    private String subject;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "file_name", updatable = false)
    private String fileName;

    @Column(name = "attachment_id", updatable = false)
    private UUID attachmentId;

    @Column(name = "party_id")
    private UUID supplierId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InboxBillStatus status = InboxBillStatus.NEEDS_REVIEW;

    /** Why a person has to look at it. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private List<Reason> reasons;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rate_changes", nullable = false, columnDefinition = "jsonb")
    private List<RateChange> rateChanges = List.of();

    @Column(name = "invoice_no")
    private String invoiceNo;

    @Column(name = "invoice_date")
    private LocalDate invoiceDate;

    @Column(name = "purchase_invoice_id")
    private UUID purchaseInvoiceId;

    protected PurchaseInboxBill() {
    }

    /** {@code attachment} null: there is no file, or it was refused, and {@code reasons} say so. */
    public PurchaseInboxBill(UUID id, UUID tenantId, Origin origin, UUID attachment, List<String> reasons, UUID by,
            Instant now) {
        super(id, tenantId, by, now);
        this.mailKey = origin.mailKey();
        this.partNo = origin.partNo();
        this.sender = origin.sender();
        this.subject = origin.subject();
        this.fileName = origin.fileName();
        this.receivedAt = getCreatedAt();
        this.attachmentId = attachment;
        this.reasons = reasons.stream().map(Reason::new).toList();
    }

    public void drafted(Findings findings, UUID draft, UUID by, Instant now) {
        set(InboxBillStatus.DRAFTED, findings, List.of(), by, now);
        this.purchaseInvoiceId = draft;
    }

    public void needsReview(Findings findings, List<String> why, UUID by, Instant now) {
        set(InboxBillStatus.NEEDS_REVIEW, findings, why, by, now);
    }

    public void dismiss(UUID by, Instant now) {
        this.status = InboxBillStatus.DISMISSED;
        this.rateChanges = List.of();
        touched(by, now);
    }

    private void set(InboxBillStatus outcome, Findings findings, List<String> why, UUID by, Instant now) {
        this.status = outcome;
        this.supplierId = findings.supplierId();
        this.invoiceNo = findings.invoiceNo();
        this.invoiceDate = findings.invoiceDate();
        this.rateChanges = List.copyOf(findings.rateChanges());
        this.reasons = why.stream().map(Reason::new).toList();
        touched(by, now);
    }

    public String getSender() {
        return sender;
    }

    public String getSubject() {
        return subject;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public String getFileName() {
        return fileName;
    }

    public UUID getAttachmentId() {
        return attachmentId;
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public InboxBillStatus getStatus() {
        return status;
    }

    public List<String> getReasons() {
        return reasons.stream().map(Reason::text).toList();
    }

    public List<RateChange> getRateChanges() {
        return rateChanges;
    }

    public String getInvoiceNo() {
        return invoiceNo;
    }

    public LocalDate getInvoiceDate() {
        return invoiceDate;
    }

    public UUID getPurchaseInvoiceId() {
        return purchaseInvoiceId;
    }
}

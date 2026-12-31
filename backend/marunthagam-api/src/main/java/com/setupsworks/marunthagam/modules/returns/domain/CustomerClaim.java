package com.setupsworks.marunthagam.modules.returns.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

/** A claim a customer makes on us. A record only: it moves no stock and posts no credit note. */
@Entity
@Table(name = "customer_claim")
public class CustomerClaim extends Claim {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CustomerClaimStatus status = CustomerClaimStatus.OPEN;

    /** The customer's bill the claim is about. */
    @Column(name = "invoice_ref")
    private String invoiceRef;

    @Column(name = "invoice_date")
    private LocalDate invoiceDate;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @OneToMany(mappedBy = "claim", cascade = CascadeType.PERSIST, orphanRemoval = true)
    @OrderBy("lineNo")
    private List<CustomerClaimLine> lines = new ArrayList<>();

    protected CustomerClaim() {
    }

    public CustomerClaim(UUID tenantId, Number number, Content content, Bill bill, UUID idempotencyKey, UUID by,
            Instant now) {
        super(tenantId, number, content, idempotencyKey, by, now);
        this.invoiceRef = bill.ref();
        this.invoiceDate = bill.date();
        addLines(content, by, now);
    }

    /**
     * First step of a change: flush after it, so the old lines are gone before new ones take their line numbers.
     */
    public void removeLines() {
        lines.clear();
    }

    /** Second step: the new content, with its lines. */
    public void change(Content content, Bill bill, UUID by, Instant now) {
        describe(content);
        this.invoiceRef = bill.ref();
        this.invoiceDate = bill.date();
        addLines(content, by, now);
        touched(by, now);
    }

    private void addLines(Content content, UUID by, Instant now) {
        for (LineContent line : content.lines()) {
            lines.add(new CustomerClaimLine(this, lines.size() + 1, line, by, now));
        }
    }

    /** The customer's bill, as they gave it; both may be null. */
    public record Bill(String ref, LocalDate date) {
    }

    public void resolve(CreditNote note, UUID by, Instant now) {
        this.status = CustomerClaimStatus.RESOLVED;
        credited(note);
        touched(by, now);
        this.resolvedAt = getUpdatedAt();
    }

    /** {@code to} is REJECTED or CANCELLED; the reason says why. */
    public void close(CustomerClaimStatus to, String reason, UUID by, Instant now) {
        this.status = to;
        touched(by, now);
        closed(reason);
    }

    public CustomerClaimStatus getStatus() {
        return status;
    }

    public String getInvoiceRef() {
        return invoiceRef;
    }

    public LocalDate getInvoiceDate() {
        return invoiceDate;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public List<CustomerClaimLine> getLines() {
        return Collections.unmodifiableList(lines);
    }
}

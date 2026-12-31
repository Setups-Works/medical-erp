package com.setupsworks.marunthagam.modules.returns.domain;

import java.time.Instant;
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

/** A claim on a supplier for expired or broken stock. A record only: it takes no stock out and posts no voucher. */
@Entity
@Table(name = "supplier_claim")
public class SupplierClaim extends Claim {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SupplierClaimStatus status = SupplierClaimStatus.OPEN;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "settled_at")
    private Instant settledAt;

    @OneToMany(mappedBy = "claim", cascade = CascadeType.PERSIST, orphanRemoval = true)
    @OrderBy("lineNo")
    private List<SupplierClaimLine> lines = new ArrayList<>();

    protected SupplierClaim() {
    }

    public SupplierClaim(UUID tenantId, Number number, Content content, UUID idempotencyKey, UUID by,
            Instant now) {
        super(tenantId, number, content, idempotencyKey, by, now);
        addLines(content, by, now);
    }

    /**
     * First step of a change: flush after it, so the old lines are gone before new ones take their line numbers.
     */
    public void removeLines() {
        lines.clear();
    }

    /** Second step: the new content, with its lines. */
    public void change(Content content, UUID by, Instant now) {
        describe(content);
        addLines(content, by, now);
        touched(by, now);
    }

    private void addLines(Content content, UUID by, Instant now) {
        for (LineContent line : content.lines()) {
            lines.add(new SupplierClaimLine(this, lines.size() + 1, line, by, now));
        }
    }

    public void submit(UUID by, Instant now) {
        this.status = SupplierClaimStatus.SUBMITTED;
        touched(by, now);
        this.submittedAt = getUpdatedAt();
    }

    public void settle(CreditNote note, UUID by, Instant now) {
        this.status = SupplierClaimStatus.SETTLED;
        credited(note);
        touched(by, now);
        this.settledAt = getUpdatedAt();
    }

    /** {@code to} is REJECTED or CANCELLED; the reason says why. */
    public void close(SupplierClaimStatus to, String reason, UUID by, Instant now) {
        this.status = to;
        touched(by, now);
        closed(reason);
    }

    public SupplierClaimStatus getStatus() {
        return status;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getSettledAt() {
        return settledAt;
    }

    public List<SupplierClaimLine> getLines() {
        return Collections.unmodifiableList(lines);
    }
}

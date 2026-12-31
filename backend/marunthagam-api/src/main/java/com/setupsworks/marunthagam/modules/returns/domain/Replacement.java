package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

/**
 * A promise to replace returned goods in kind. It moves no stock and no money: the invoice the goods go out on does.
 * It is done when every line has been supplied in full.
 */
@Entity
@Table(name = "replacement")
public class Replacement extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private ReturnPlace place;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false, updatable = false)
    private ReturnParty customer;

    @Column(updatable = false)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReplacementStatus status = ReplacementStatus.OPEN;

    @Column(name = "fulfilled_at")
    private Instant fulfilledAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @OneToMany(mappedBy = "replacement", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<ReplacementLine> lines = new ArrayList<>();

    protected Replacement() {
    }

    /** Who it is for and the number it was given. */
    public record Header(ReturnPlace place, NoteNumber number, ReturnParty customer, String notes) {
    }

    /** A quantity promised for one returned line. */
    public record LineContent(UUID returnLineId, UUID itemId, String itemName, BigDecimal qty) {
    }

    public Replacement(UUID tenantId, Header header, List<LineContent> promised, UUID idempotencyKey, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.place = header.place();
        this.fyId = header.number().fyId();
        this.docNo = header.number().docNo();
        this.docDate = header.number().docDate();
        this.customer = header.customer();
        this.notes = header.notes();
        this.idempotencyKey = idempotencyKey;
        for (LineContent line : promised) {
            lines.add(new ReplacementLine(this, lines.size() + 1, line, by, now));
        }
    }

    /** Called once per recorded invoice, after its lines ({@link ReplacementLine#supply}); it may be done now. */
    public void supplied(UUID by, Instant now) {
        touched(by, now);
        if (lines.stream().allMatch(line -> line.getRemaining().signum() == 0)) {
            this.status = ReplacementStatus.FULFILLED;
            this.fulfilledAt = getUpdatedAt();
        }
    }

    public void cancel(String why, UUID by, Instant now) {
        touched(by, now);
        this.status = ReplacementStatus.CANCELLED;
        this.cancelledAt = getUpdatedAt();
        this.cancelReason = why;
    }

    public BigDecimal getQtyDue() {
        return lines.stream().map(ReplacementLine::getQtyDue).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getQtyReplaced() {
        return lines.stream().map(ReplacementLine::getQtyReplaced).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public ReturnPlace getPlace() {
        return place;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public ReturnParty getCustomer() {
        return customer;
    }

    public String getNotes() {
        return notes;
    }

    public ReplacementStatus getStatus() {
        return status;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public List<ReplacementLine> getLines() {
        return Collections.unmodifiableList(lines);
    }
}

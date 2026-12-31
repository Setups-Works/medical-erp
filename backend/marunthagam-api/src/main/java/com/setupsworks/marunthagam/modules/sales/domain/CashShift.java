package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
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

/** One cash-drawer session at a branch counter (POS-14). Closing freezes its figures as the day-end report. */
@Entity
@Table(name = "cash_shift")
public class CashShift extends TenantScopedEntity {

    public enum Status {
        OPEN, CLOSED
    }

    /** Notes or coins of one denomination. */
    public record Count(int denomination, int notes, BigDecimal amount) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private SaleBranch branch;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private Instant openedAt;

    @Column(name = "opened_by", nullable = false, updatable = false)
    private UUID openedBy;

    @Column(name = "opening_float", nullable = false, updatable = false)
    private BigDecimal openingFloat;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closed_by")
    private UUID closedBy;

    @Column(name = "bills_count")
    private Integer billsCount;

    @Column(name = "sales_total")
    private BigDecimal salesTotal;

    @Column(name = "expected_cash")
    private BigDecimal expectedCash;

    @Column(name = "counted_cash")
    private BigDecimal countedCash;

    private BigDecimal variance;

    @Column(name = "close_note")
    private String closeNote;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "cash_refunds", nullable = false)
    private BigDecimal cashRefunds;

    @Column(name = "voucher_cash", nullable = false)
    private BigDecimal voucherCash;

    @OneToMany(mappedBy = "shift", cascade = CascadeType.PERSIST)
    @OrderBy("denomination desc")
    private List<CashShiftCount> counts = new ArrayList<>();

    @OneToMany(mappedBy = "shift", cascade = CascadeType.PERSIST)
    @OrderBy("tender")
    private List<CashShiftTender> tenders = new ArrayList<>();

    protected CashShift() {
    }

    public CashShift(UUID tenantId, SaleBranch branch, BigDecimal openingFloat, UUID key, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branch = branch;
        this.status = Status.OPEN;
        this.openedAt = now;
        this.openedBy = by;
        this.openingFloat = openingFloat;
        this.idempotencyKey = key;
        this.cashRefunds = BigDecimal.ZERO;
        this.voucherCash = BigDecimal.ZERO;
    }

    /** What the drawer should hold, given what came in since it was opened. */
    public BigDecimal expected(CashFigures figures) {
        return openingFloat.add(figures.cash());
    }

    public void close(CashFigures figures, BigDecimal counted, List<Count> counts, String note, UUID by, Instant now) {
        touched(by, now);
        this.status = Status.CLOSED;
        this.closedAt = now;
        this.closedBy = by;
        this.billsCount = figures.bills();
        this.salesTotal = figures.salesTotal();
        this.cashRefunds = figures.refunds();
        this.voucherCash = figures.voucherCash();
        this.expectedCash = expected(figures);
        this.countedCash = counted;
        this.variance = counted.subtract(expectedCash);
        this.closeNote = note;
        counts.stream().sorted(Comparator.comparingInt(Count::denomination).reversed())
                .forEach(c -> this.counts.add(new CashShiftCount(this, c)));
        new TreeMap<>(figures.tenders()).forEach((tender, amount) -> tenders.add(new CashShiftTender(this, tender, amount)));
    }

    public UUID getBranchId() {
        return branch.getId();
    }

    public String getBranchName() {
        return branch.getName();
    }

    public List<CashShiftCount> getCounts() {
        return counts;
    }

    public List<CashShiftTender> getTenders() {
        return tenders;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getOpenedAt() {
        return openedAt;
    }

    public UUID getOpenedBy() {
        return openedBy;
    }

    public BigDecimal getOpeningFloat() {
        return openingFloat;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public UUID getClosedBy() {
        return closedBy;
    }

    public Integer getBillsCount() {
        return billsCount;
    }

    public BigDecimal getSalesTotal() {
        return salesTotal;
    }

    public BigDecimal getExpectedCash() {
        return expectedCash;
    }

    public BigDecimal getCountedCash() {
        return countedCash;
    }

    public BigDecimal getVariance() {
        return variance;
    }

    public String getCloseNote() {
        return closeNote;
    }

    public BigDecimal getCashRefunds() {
        return cashRefunds;
    }

    public BigDecimal getVoucherCash() {
        return voucherCash;
    }
}

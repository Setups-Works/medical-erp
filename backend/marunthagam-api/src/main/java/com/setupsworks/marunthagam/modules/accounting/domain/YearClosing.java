package com.setupsworks.marunthagam.modules.accounting.domain;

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
import jakarta.persistence.Table;

/** What a financial year's closing recorded (PLT-04). Reopening the year keeps it as history; closing again adds one. */
@Entity
@Table(name = "fy_closing")
public class YearClosing extends TenantScopedEntity {

    public static final String CLOSED = "CLOSED";

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID yearId;

    @Column(nullable = false)
    private String status = CLOSED;

    @Column(nullable = false, updatable = false)
    private BigDecimal income;

    @Column(nullable = false, updatable = false)
    private BigDecimal expense;

    @Column(name = "net_profit", nullable = false, updatable = false)
    private BigDecimal netProfit;

    @Column(name = "stock_value", nullable = false, updatable = false)
    private BigDecimal stockValue = BigDecimal.ZERO;

    @Column(name = "ledgers", nullable = false, updatable = false)
    private int ledgers;

    @Column(name = "lock_id", updatable = false)
    private UUID lockId;

    @Column(updatable = false)
    private String note;

    @Column(name = "closed_at", nullable = false, updatable = false)
    private Instant closedAt;

    @Column(name = "closed_by", updatable = false)
    private UUID closedBy;

    @Column(name = "reopened_at")
    private Instant reopenedAt;

    @Column(name = "reopened_by")
    private UUID reopenedBy;

    @Column(name = "reopen_reason")
    private String reopenReason;

    @OneToMany(mappedBy = "closing", cascade = CascadeType.PERSIST)
    private List<YearClosingLedger> ledgerLines = new ArrayList<>();

    @OneToMany(mappedBy = "closing", cascade = CascadeType.PERSIST)
    private List<YearClosingStock> stockLines = new ArrayList<>();

    protected YearClosing() {
    }

    public YearClosing(UUID tenantId, UUID yearId, BigDecimal income, BigDecimal expense, UUID lockId, String note,
            UUID by, Instant now) {
        super(tenantId, by, now);
        this.yearId = yearId;
        this.income = income;
        this.expense = expense;
        this.netProfit = income.subtract(expense);
        this.lockId = lockId;
        this.note = note;
        this.closedAt = now;
        this.closedBy = by;
    }

    /** One ledger's balance on the last day and what the year did to it, Dr positive. */
    public void addLedger(UUID ledgerId, String name, String kind, BigDecimal balance, BigDecimal movement) {
        ledgerLines.add(new YearClosingLedger(this, ledgerId, name, kind, balance, movement));
        ledgers++;
    }

    public void addStock(UUID branchId, UUID itemId, String itemName, BigDecimal qty, BigDecimal value) {
        stockLines.add(new YearClosingStock(this, branchId, itemId, itemName, qty, value));
        stockValue = stockValue.add(value);
    }

    public void reopen(String reason, UUID by, Instant now) {
        status = "REOPENED";
        reopenedAt = now;
        reopenedBy = by;
        reopenReason = reason;
        touched(by, now);
    }

    public UUID getYearId() {
        return yearId;
    }

    public String getStatus() {
        return status;
    }

    public BigDecimal getIncome() {
        return income;
    }

    public BigDecimal getExpense() {
        return expense;
    }

    public BigDecimal getNetProfit() {
        return netProfit;
    }

    public BigDecimal getStockValue() {
        return stockValue;
    }

    public int getLedgers() {
        return ledgers;
    }

    public UUID getLockId() {
        return lockId;
    }

    public String getNote() {
        return note;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public Instant getReopenedAt() {
        return reopenedAt;
    }

    public String getReopenReason() {
        return reopenReason;
    }
}

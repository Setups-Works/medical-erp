package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Commission of a salesman or an agent for a period, less TDS (RPT-21). It is never edited, only cancelled. */
@Entity
@Table(name = "commission_voucher")
public class CommissionVoucher extends TenantScopedEntity {

    private static final String CANCELLED = "CANCELLED";

    @Column(name = "doc_no", nullable = false, updatable = false)
    private int number;

    @Column(name = "payee_type", nullable = false, updatable = false)
    private String payeeType;

    @Column(name = "salesman_id", updatable = false)
    private UUID salesmanId;

    @Column(name = "agent_id", updatable = false)
    private UUID agentId;

    @Column(name = "payee_name", nullable = false, updatable = false)
    private String payeeName;

    @Column(name = "voucher_date", nullable = false, updatable = false)
    private LocalDate date;

    @Column(name = "from_date", nullable = false, updatable = false)
    private LocalDate from;

    @Column(name = "to_date", nullable = false, updatable = false)
    private LocalDate to;

    @Column(name = "side", nullable = false, updatable = false)
    private String side;

    @Column(name = "base_amount", nullable = false, updatable = false)
    private BigDecimal baseAmount;

    @Column(name = "percent", nullable = false, updatable = false)
    private BigDecimal percent;

    @Column(name = "commission", nullable = false, updatable = false)
    private BigDecimal commission;

    @Column(name = "tds_percent", nullable = false, updatable = false)
    private BigDecimal tdsPercent;

    @Column(name = "tds_amount", nullable = false, updatable = false)
    private BigDecimal tdsAmount;

    @Column(name = "status", nullable = false)
    private String status = "POSTED";

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    protected CommissionVoucher() {
    }

    public CommissionVoucher(UUID id, UUID tenantId, int number, String payeeType, UUID salesmanId, UUID agentId,
            String payeeName, LocalDate date, LocalDate from, LocalDate to, String side, BigDecimal baseAmount,
            BigDecimal percent, BigDecimal commission, BigDecimal tdsPercent, BigDecimal tdsAmount, UUID by,
            Instant now) {
        super(id, tenantId, by, now);
        this.number = number;
        this.payeeType = payeeType;
        this.salesmanId = salesmanId;
        this.agentId = agentId;
        this.payeeName = payeeName;
        this.date = date;
        this.from = from;
        this.to = to;
        this.side = side;
        this.baseAmount = baseAmount;
        this.percent = percent;
        this.commission = commission;
        this.tdsPercent = tdsPercent;
        this.tdsAmount = tdsAmount;
    }

    public void cancel(String reason, UUID by, Instant now) {
        status = CANCELLED;
        cancelReason = reason;
        cancelledAt = now;
        touched(by, now);
    }

    public boolean isCancelled() {
        return CANCELLED.equals(status);
    }

    /** What the payee gets. */
    public BigDecimal getPayable() {
        return commission.subtract(tdsAmount);
    }

    public int getNumber() {
        return number;
    }

    public String getPayeeType() {
        return payeeType;
    }

    public UUID getSalesmanId() {
        return salesmanId;
    }

    public UUID getAgentId() {
        return agentId;
    }

    public String getPayeeName() {
        return payeeName;
    }

    public LocalDate getDate() {
        return date;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    public String getSide() {
        return side;
    }

    public BigDecimal getBaseAmount() {
        return baseAmount;
    }

    public BigDecimal getPercent() {
        return percent;
    }

    public BigDecimal getCommission() {
        return commission;
    }

    public BigDecimal getTdsPercent() {
        return tdsPercent;
    }

    public BigDecimal getTdsAmount() {
        return tdsAmount;
    }

    public String getStatus() {
        return status;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }
}

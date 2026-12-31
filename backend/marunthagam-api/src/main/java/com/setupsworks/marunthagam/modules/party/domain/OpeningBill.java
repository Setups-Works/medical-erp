package com.setupsworks.marunthagam.modules.party.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** An unpaid bill a party started with. The party's opening balance is the sum of these. */
@Entity
@Table(name = "party_opening_bill")
public class OpeningBill extends TenantScopedEntity {

    @Column(name = "party_id", nullable = false, updatable = false)
    private UUID partyId;

    @Column(name = "bill_no", nullable = false)
    private String billNo;

    @Column(name = "bill_date", nullable = false)
    private LocalDate billDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 2)
    private String side;

    protected OpeningBill() {
    }

    public OpeningBill(Party party, String billNo, LocalDate billDate, LocalDate dueDate, BigDecimal amount, String side,
            UUID by, Instant now) {
        super(party.getTenantId(), by, now);
        this.partyId = party.getId();
        this.billNo = billNo;
        this.billDate = billDate;
        this.dueDate = dueDate;
        this.amount = amount;
        this.side = side;
    }

    public String getBillNo() {
        return billNo;
    }

    public LocalDate getBillDate() {
        return billDate;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}

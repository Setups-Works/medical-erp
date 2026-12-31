package com.setupsworks.marunthagam.modules.payment.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A run of cheque numbers of one bank account (ACC-16). A closed book issues no more leaves. */
@Entity
@Table(name = "cheque_book")
public class ChequeBook extends TenantScopedEntity {

    public enum Status { ACTIVE, CLOSED }

    private static final int MIN_DIGITS = 6;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bank_account_id", nullable = false, updatable = false)
    private BankAccount bankAccount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "format_id", nullable = false, updatable = false)
    private ChequeFormat format;

    @Column(name = "from_no", nullable = false, updatable = false)
    private int fromNo;

    @Column(name = "to_no", nullable = false, updatable = false)
    private int toNo;

    /** How many digits a number is printed with. */
    @Column(nullable = false, updatable = false)
    private int digits;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    protected ChequeBook() {
    }

    public ChequeBook(BankAccount bankAccount, ChequeFormat format, int fromNo, int toNo, UUID by, Instant now) {
        super(bankAccount.getTenantId(), by, now);
        this.bankAccount = bankAccount;
        this.format = format;
        this.fromNo = fromNo;
        this.toNo = toNo;
        this.digits = Math.max(MIN_DIGITS, String.valueOf(toNo).length());
        this.status = Status.ACTIVE;
    }

    public void close(UUID by, Instant now) {
        this.status = Status.CLOSED;
        touched(by, now);
    }

    /** A number as it is printed, with leading zeros. */
    public String printed(int leafNo) {
        return String.format("%0" + digits + "d", leafNo);
    }

    public boolean isClosed() {
        return status == Status.CLOSED;
    }

    public int getLeafCount() {
        return toNo - fromNo + 1;
    }

    public String getFirstNumber() {
        return printed(fromNo);
    }

    public String getLastNumber() {
        return printed(toNo);
    }

    public BankAccount getBankAccount() {
        return bankAccount;
    }

    public ChequeFormat getFormat() {
        return format;
    }

    public Status getStatus() {
        return status;
    }
}

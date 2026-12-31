package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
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
import jakarta.persistence.Table;

/**
 * A gift voucher (CRM-09), or what is kept of an exchanged return. The balance only moves with an entry. The code is as good as
 * cash: show it only to who may sell vouchers.
 */
@Entity
@Table(name = "gift_voucher")
public class GiftVoucher extends TenantScopedEntity {

    /** Used up and expired are not stored: they follow from the balance and the last day ({@link GiftVoucherRules#state}). */
    public enum Status {
        ACTIVE, CANCELLED, CLOSED
    }

    /** Checked by the service. {@code creditNoteId}: set when it holds the value of an exchanged return. */
    public record Content(UUID companyId, SaleBranch branch, String code, BigDecimal value, LocalDate soldOn, LocalDate expiresOn,
            SaleParty party, String recipient, UUID creditNoteId) {
    }

    /** What moved the balance. {@code after}: what is left; {@code branchId}: where it happened. */
    public record Movement(GiftVoucherEntry.Kind kind, UUID branchId, BigDecimal amount, BigDecimal after, LocalDate on,
            String tender, String reference, UUID invoiceId, String note) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private SaleBranch branch;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id", updatable = false)
    private SaleParty party;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(name = "face_value", nullable = false, updatable = false)
    private BigDecimal faceValue;

    @Column(nullable = false)
    private BigDecimal balance;

    @Column(name = "sold_on", nullable = false, updatable = false)
    private LocalDate soldOn;

    @Column(name = "expires_on", nullable = false)
    private LocalDate expiresOn;

    @Column(updatable = false)
    private String recipient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "sales_credit_note_id", updatable = false)
    private UUID creditNoteId;

    @OneToMany(mappedBy = "voucher", cascade = CascadeType.PERSIST)
    private List<GiftVoucherEntry> entries = new ArrayList<>();

    protected GiftVoucher() {
    }

    public GiftVoucher(UUID id, UUID tenantId, Content c, UUID by, Instant now) {
        super(id, tenantId, by, now);
        this.companyId = c.companyId();
        this.branch = c.branch();
        this.code = c.code();
        this.faceValue = c.value();
        this.balance = c.value();
        this.soldOn = c.soldOn();
        this.expiresOn = c.expiresOn();
        this.party = c.party();
        this.recipient = c.recipient();
        this.creditNoteId = c.creditNoteId();
        this.status = Status.ACTIVE;
    }

    /** How the balance came in; the first entry of every voucher. */
    public GiftVoucherEntry open(GiftVoucherEntry.Kind kind, String tender, String reference, String note, UUID by, Instant now) {
        return add(new Movement(kind, branch.getId(), faceValue, faceValue, soldOn, tender, reference, null, note), by, now);
    }

    public GiftVoucherEntry move(Movement m, Status next, UUID by, Instant now) {
        touched(by, now);
        this.balance = m.after();
        this.status = next;
        return add(m, by, now);
    }

    private GiftVoucherEntry add(Movement m, UUID by, Instant now) {
        GiftVoucherEntry entry = new GiftVoucherEntry(this, m, by, now);
        entries.add(entry);
        return entry;
    }

    public void extend(LocalDate lastDay, UUID by, Instant now) {
        touched(by, now);
        this.expiresOn = lastDay;
    }

    public GiftVoucherRules.State state(LocalDate day) {
        return GiftVoucherRules.state(status.name(), balance, expiresOn, day);
    }

    /** All a list or the counter may show of the code. */
    public String getLast4() {
        return code.substring(8);
    }

    public UUID getBranchId() {
        return branch.getId();
    }

    public String getBranchName() {
        return branch.getName();
    }

    public UUID getPartyId() {
        return party == null ? null : party.getId();
    }

    public String getPartyName() {
        return party == null ? null : party.getName();
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public String getCode() {
        return code;
    }

    public BigDecimal getFaceValue() {
        return faceValue;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public LocalDate getSoldOn() {
        return soldOn;
    }

    public LocalDate getExpiresOn() {
        return expiresOn;
    }

    public String getRecipient() {
        return recipient;
    }

    public Status getStatus() {
        return status;
    }

    public UUID getCreditNoteId() {
        return creditNoteId;
    }
}

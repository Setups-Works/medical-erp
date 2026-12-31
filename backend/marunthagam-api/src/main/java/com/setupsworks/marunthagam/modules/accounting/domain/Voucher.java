package com.setupsworks.marunthagam.modules.accounting.domain;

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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

/**
 * One posted voucher. It never changes (a trigger refuses it): a mistake is put right by the mirror voucher, whose type
 * ends in {@link #REVERSAL}. There is one voucher of a type per source document.
 */
@Entity
@Table(name = "voucher")
public class Voucher extends TenantScopedEntity {

    public static final String REVERSAL = "_REVERSAL";

    @Column(name = "branch_id", updatable = false)
    private UUID branchId;

    @Column(name = "voucher_type", nullable = false, updatable = false)
    private String voucherType;

    @Column(name = "voucher_date", nullable = false, updatable = false)
    private LocalDate date;

    @Column(name = "source_type", nullable = false, updatable = false)
    private String sourceType;

    @Column(name = "source_id", nullable = false, updatable = false)
    private UUID sourceId;

    @Column(updatable = false)
    private String narration;

    /** What the debit side adds up to; the database checks that the credit side agrees. */
    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal total = BigDecimal.ZERO;

    @OneToMany(mappedBy = "voucher", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<VoucherEntry> entries = new ArrayList<>();

    protected Voucher() {
    }

    public Voucher(UUID tenantId, UUID branchId, String voucherType, LocalDate date, String sourceType, UUID sourceId,
            String narration, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.voucherType = voucherType;
        this.date = date;
        this.sourceType = sourceType;
        this.sourceId = sourceId;
        this.narration = narration;
    }

    /** Only while the voucher is being made. */
    public void add(UUID ledgerId, String side, BigDecimal amount) {
        entries.add(new VoucherEntry(this, entries.size() + 1, ledgerId, side, amount));
        if ("DR".equals(side)) {
            total = total.add(amount);
        }
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getVoucherType() {
        return voucherType;
    }

    public LocalDate getDate() {
        return date;
    }

    public String getSourceType() {
        return sourceType;
    }

    public UUID getSourceId() {
        return sourceId;
    }

    public String getNarration() {
        return narration;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public List<VoucherEntry> getEntries() {
        return Collections.unmodifiableList(entries);
    }
}

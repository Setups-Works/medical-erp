package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * One ledger of the books: a system one (copied from {@link SystemLedger}, it keeps its code for good), a party's own, or
 * one the business added.
 */
@Entity
@Table(name = "ledger_account")
public class LedgerAccount extends TenantScopedEntity {

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    /** ASSET, LIABILITY, EQUITY, INCOME or EXPENSE; the same as its group's nature. */
    @Column(nullable = false, updatable = false)
    private String kind;

    @Column(name = "opening_balance", nullable = false, precision = 18, scale = 4)
    private BigDecimal openingBalance = BigDecimal.ZERO;

    /** DR or CR; null exactly when there is no opening balance. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "opening_side", length = 2)
    private String openingSide;

    @Column(name = "system_code")
    private String systemCode;

    /** The supplier or customer this ledger belongs to. */
    @Column(name = "party_id", updatable = false)
    private UUID partyId;

    @Column(name = "group_id")
    private UUID groupId;

    protected LedgerAccount() {
    }

    private LedgerAccount(UUID tenantId, String code, String name, String kind, UUID groupId, UUID by, Instant now) {
        super(tenantId, by, now);
        this.code = code;
        this.name = name;
        this.kind = kind;
        this.groupId = groupId;
    }

    public static LedgerAccount own(UUID tenantId, String code, String name, String kind, UUID groupId, UUID by,
            Instant now) {
        return new LedgerAccount(tenantId, code, name, kind, groupId, by, now);
    }

    public static LedgerAccount ofSystem(SystemLedger ledger, UUID tenantId, String code, UUID groupId, UUID by,
            Instant now) {
        LedgerAccount account = new LedgerAccount(tenantId, code, ledger.getName(), ledger.getKind(), groupId, by, now);
        account.systemCode = ledger.getCode();
        return account;
    }

    public static LedgerAccount ofParty(UUID tenantId, UUID partyId, String code, String name, String kind,
            UUID groupId, UUID by, Instant now) {
        LedgerAccount account = new LedgerAccount(tenantId, code, name, kind, groupId, by, now);
        account.partyId = partyId;
        return account;
    }

    public void rename(String newName, UUID by, Instant now) {
        this.name = newName;
        touched(by, now);
    }

    public void putUnder(UUID group, UUID by, Instant now) {
        this.groupId = group;
        touched(by, now);
    }

    /** The business already kept this ledger under the same name: it becomes the system one, so there is no twin. */
    public void becomeSystem(SystemLedger ledger, UUID group, UUID by, Instant now) {
        this.systemCode = ledger.getCode();
        putUnder(group, by, now);
    }

    /** Zero clears it. */
    public void setOpening(BigDecimal amount, String side, UUID by, Instant now) {
        this.openingBalance = amount;
        this.openingSide = amount.signum() == 0 ? null : side;
        touched(by, now);
    }

    public boolean isSystem() {
        return systemCode != null;
    }

    public boolean isParty() {
        return partyId != null;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getKind() {
        return kind;
    }

    public BigDecimal getOpeningBalance() {
        return openingBalance;
    }

    public String getOpeningSide() {
        return openingSide;
    }

    public String getSystemCode() {
        return systemCode;
    }

    public UUID getPartyId() {
        return partyId;
    }

    public UUID getGroupId() {
        return groupId;
    }
}

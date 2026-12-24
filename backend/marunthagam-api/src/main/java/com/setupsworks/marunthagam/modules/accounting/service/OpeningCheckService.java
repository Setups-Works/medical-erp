package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountStore;
import com.setupsworks.marunthagam.modules.party.api.OpeningBalances;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The opening Dr = Cr check (AUT-10, PLT-26): the opening balances of suppliers, customers and retailers plus the
 * imported ledger accounts must debit as much as they credit. Read-only; needs {@code accounting.opening.view}. Money
 * is a 4-place decimal string (BigDecimal HALF_UP, never double). The difference is shown, never forced: the owner or
 * accountant adds the missing ledger line (usually capital or stock) and imports it. Stock value is not counted here:
 * enter it as a ledger line like any other account.
 */
@Service
public class OpeningCheckService {

    public static final String VIEW = "accounting.opening.view";

    private final LedgerAccountStore ledger;
    private final OpeningBalances parties;
    private final PermissionChecker permissions;

    OpeningCheckService(LedgerAccountStore ledger, OpeningBalances parties, PermissionChecker permissions) {
        this.ledger = ledger;
        this.parties = parties;
        this.permissions = permissions;
    }

    @Schema(name = "OpeningSide")
    public record Side(String debit, String credit) {
    }

    /** {@code differenceSide} is DR when debits exceed credits, CR when credits exceed debits, NIL when equal. */
    @Schema(name = "OpeningBalanceCheck")
    public record Check(Side ledgerAccounts, Side parties, Side total, String difference, String differenceSide,
            boolean balanced, boolean anyRecorded) {
    }

    @Transactional(readOnly = true)
    public Check check() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LedgerAccountStore.Totals l = ledger.totals(tenantId);
        OpeningBalances.OpeningTotals p = parties.openingTotals(tenantId);
        BigDecimal dr = l.debit().add(p.debit());
        BigDecimal cr = l.credit().add(p.credit());
        BigDecimal diff = dr.subtract(cr);
        return new Check(side(l.debit(), l.credit()), side(p.debit(), p.credit()), side(dr, cr),
                scale(diff.abs()), diff.signum() > 0 ? "DR" : diff.signum() < 0 ? "CR" : "NIL", diff.signum() == 0,
                dr.signum() > 0 || cr.signum() > 0);
    }

    private static Side side(BigDecimal debit, BigDecimal credit) {
        return new Side(scale(debit), scale(credit));
    }

    private static String scale(BigDecimal v) {
        return v.setScale(4, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}

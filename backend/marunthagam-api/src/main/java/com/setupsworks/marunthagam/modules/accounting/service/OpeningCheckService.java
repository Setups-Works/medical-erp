package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.dto.response.OpeningCheckResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.OpeningCheckResponse.Side;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.SideTotal;
import com.setupsworks.marunthagam.modules.party.api.OpeningBalances;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The opening Dr = Cr check (AUT-10, PLT-26): the opening balances of suppliers, customers and retailers plus the
 * imported ledger accounts must debit as much as they credit. Read-only. Money
 * is a 4-place decimal string (BigDecimal HALF_UP, never double). The difference is shown, never forced: the owner or
 * accountant adds the missing ledger line (usually capital or stock) and imports it. Stock value is not counted here:
 * enter it as a ledger line like any other account.
 */
@Service
public class OpeningCheckService {

    private final LedgerAccountRepository ledgers;
    private final OpeningBalances parties;

    OpeningCheckService(LedgerAccountRepository ledgers, OpeningBalances parties) {
        this.ledgers = ledgers;
        this.parties = parties;
    }

    @Transactional(readOnly = true)
    public OpeningCheckResponse check() {
        UUID tenantId = TenantContext.requireTenantId();
        List<SideTotal> sums = ledgers.sumOpenings(tenantId);
        BigDecimal ledgerDebit = total(sums, "DR");
        BigDecimal ledgerCredit = total(sums, "CR");
        OpeningBalances.OpeningTotals p = parties.openingTotals(tenantId);
        BigDecimal debit = ledgerDebit.add(p.debit());
        BigDecimal credit = ledgerCredit.add(p.credit());
        BigDecimal difference = debit.subtract(credit);
        return new OpeningCheckResponse(side(ledgerDebit, ledgerCredit), side(p.debit(), p.credit()), side(debit, credit),
                AmountText.four(difference.abs()),
                difference.signum() > 0 ? "DR" : difference.signum() < 0 ? "CR" : "NIL", difference.signum() == 0,
                debit.signum() > 0 || credit.signum() > 0);
    }

    private static BigDecimal total(List<SideTotal> sums, String side) {
        return sums.stream().filter(s -> side.equals(s.getSide())).map(SideTotal::getTotal).findFirst()
                .orElse(BigDecimal.ZERO);
    }

    private static Side side(BigDecimal debit, BigDecimal credit) {
        return new Side(AmountText.four(debit), AmountText.four(credit));
    }
}

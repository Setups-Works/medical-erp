package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.api.PartyBalances;
import com.setupsworks.marunthagam.modules.party.api.PartyRoleLinks;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The party documents of the books read the outstanding and interest figures from here (PTY-25, PTY-29). */
@Service
class PartyBalancesAdapter implements PartyBalances {

    private final CustomerOutstandingService customerSide;
    private final SupplierOutstandingService supplierSide;
    private final CustomerInterestService interest;
    private final PartyRoleLinks links;

    PartyBalancesAdapter(CustomerOutstandingService customerSide, SupplierOutstandingService supplierSide,
            CustomerInterestService interest, PartyRoleLinks links) {
        this.customerSide = customerSide;
        this.supplierSide = supplierSide;
        this.interest = interest;
        this.links = links;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ContraLimits> contraLimits(UUID tenantId, UUID partyId, LocalDate asOf) {
        return links.pairOf(tenantId, partyId).map(pair -> {
            var c = customerSide.outstanding(pair.customerId(), asOf, null, 0, 1).totals();
            var s = supplierSide.outstanding(pair.supplierId(), asOf, null, 0, 1).totals();
            // Receivable is what the customer side owes us (Dr); payable is what we owe the supplier side (Cr). A balance on
            // the other side is not available to set off.
            BigDecimal receivable = side(c.outstanding(), c.outstandingSide(), "DR");
            BigDecimal payable = side(s.outstanding(), s.outstandingSide(), "CR");
            return new ContraLimits(pair.customerId(), pair.customerName(), pair.supplierId(), pair.supplierName(),
                    receivable, payable);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public InterestFigures interest(UUID tenantId, UUID customerId, LocalDate asOf) {
        var r = interest.report(customerId, asOf);
        return new InterestFigures(r.customerId(), r.customerName(), new BigDecimal(r.ratePct()), r.basis(),
                r.lines().stream().map(l -> new InterestLine(l.docId(), l.docNo(), l.dueDate(), new BigDecimal(l.openAmount()),
                        l.daysOverdue(), new BigDecimal(l.interest()))).toList(),
                new BigDecimal(r.totalInterest()));
    }

    private static BigDecimal side(String amount, String side, String wanted) {
        return wanted.equals(side) ? new BigDecimal(amount) : BigDecimal.ZERO;
    }
}

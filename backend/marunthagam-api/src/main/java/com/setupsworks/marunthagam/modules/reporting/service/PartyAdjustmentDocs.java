package com.setupsworks.marunthagam.modules.reporting.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.Doc;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.DocType;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.modules.accounting.api.PartyAdjustmentLedgerSource;

import org.springframework.stereotype.Component;

/**
 * The contra vouchers and interest notes (PTY-25, PTY-29) as documents of the customer and supplier ledgers: an interest
 * note is a debit like an invoice, a contra voucher a credit like a credit note (customer side) or a payment on account
 * (supplier side). Reversed ones are not listed. One place, so the ledger and the outstanding page agree.
 */
@Component
class PartyAdjustmentDocs {

    private final PartyAdjustmentLedgerSource source;

    PartyAdjustmentDocs(PartyAdjustmentLedgerSource source) {
        this.source = source;
    }

    /** For many customers in one query, keyed by customer id. */
    java.util.Map<UUID, List<Doc>> forCustomers(UUID tenantId, java.util.Collection<UUID> customerIds) {
        java.util.Map<UUID, List<Doc>> out = new java.util.HashMap<>();
        source.forCustomers(tenantId, customerIds).forEach((id, list) -> out.put(id, list.stream().map(PartyAdjustmentDocs::doc).toList()));
        return out;
    }

    private static Doc doc(PartyAdjustmentLedgerSource.Posted p) {
        return new Doc("CONTRA".equals(p.kind()) ? DocType.CONTRA : DocType.INTEREST_NOTE, p.id(), p.docNo(), p.docDate(),
                p.branchId(), p.branchName(), p.amount());
    }

    List<Doc> forCustomer(UUID tenantId, UUID customerId) {
        return source.forCustomer(tenantId, customerId).stream().map(p -> new Doc("CONTRA".equals(p.kind()) ? DocType.CONTRA
                : DocType.INTEREST_NOTE, p.id(), p.docNo(), p.docDate(), p.branchId(), p.branchName(), p.amount())).toList();
    }

    /** Ids of the customer's interest notes: they carry no interest of their own. */
    Set<UUID> interestNoteIds(UUID tenantId, UUID customerId) {
        return source.forCustomer(tenantId, customerId).stream().filter(p -> "INTEREST_NOTE".equals(p.kind()))
                .map(PartyAdjustmentLedgerSource.Posted::id).collect(Collectors.toSet());
    }

    /** A contra on the supplier side is money set off against the bill, not allocated to one, so it clears the oldest first. */
    List<SupplierLedgerMaths.Doc> forSupplier(UUID tenantId, UUID supplierId) {
        return source.forSupplier(tenantId, supplierId).stream().map(p -> new SupplierLedgerMaths.Doc(
                SupplierLedgerMaths.DocType.PAYMENT, p.id(), p.docNo(), p.docDate(), p.branchId(), p.branchName(), p.amount())).toList();
    }
}

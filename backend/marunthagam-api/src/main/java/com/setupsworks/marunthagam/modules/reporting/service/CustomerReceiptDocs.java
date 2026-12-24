package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.Doc;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.DocType;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.PaymentFact;
import com.setupsworks.marunthagam.modules.accounting.api.SaleOwed;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptLedgerSource;
import com.setupsworks.marunthagam.modules.sales.api.SalesLedgerSource;
import com.setupsworks.marunthagam.modules.sales.api.SalesLedgerSource.LedgerInvoice;

import org.springframework.stereotype.Component;

/**
 * Everything a customer has paid, as ledger documents: recorded receipts, and what was paid when each bill was made
 * (the bill less what the books still show as owed). Each names the invoices it pays.
 */
@Component
class CustomerReceiptDocs {

    /** {@code docs} and {@code facts} share ids; both oldest first. */
    record Receipts(List<Doc> docs, List<PaymentFact> facts) {

        static Receipts none() {
            return new Receipts(new ArrayList<>(), new ArrayList<>());
        }
    }

    private final CustomerReceiptLedgerSource recorded;
    private final SalesLedgerSource invoices;
    private final SaleOwed owed;

    CustomerReceiptDocs(CustomerReceiptLedgerSource recorded, SalesLedgerSource invoices, SaleOwed owed) {
        this.recorded = recorded;
        this.invoices = invoices;
        this.owed = owed;
    }

    Receipts forCustomer(UUID tenantId, UUID customerId) {
        return forCustomers(tenantId, List.of(customerId)).getOrDefault(customerId, Receipts.none());
    }

    Map<UUID, Receipts> forCustomers(UUID tenantId, Collection<UUID> customerIds) {
        Map<UUID, Receipts> out = new HashMap<>();
        Map<UUID, List<LedgerInvoice>> bills = invoices.postedInvoicesOf(tenantId, customerIds);
        Map<UUID, BigDecimal> stillOwed = owed.owed(tenantId,
                bills.values().stream().flatMap(List::stream).map(LedgerInvoice::id).toList());
        bills.forEach((customer, list) -> list.forEach(i -> {
            BigDecimal left = stillOwed.get(i.id());
            BigDecimal paid = left == null ? BigDecimal.ZERO : i.amount().subtract(left);
            if (paid.signum() > 0) {
                UUID id = UUID.nameUUIDFromBytes(("paid-on-bill:" + i.id()).getBytes(StandardCharsets.UTF_8));
                add(out, customer, new Doc(DocType.RECEIPT, id, i.docNo(), i.docDate(), i.branchId(), i.branchName(), paid),
                        Map.of(i.id(), paid));
            }
        }));
        recorded.countedReceipts(tenantId, customerIds).forEach(r -> add(out, r.customerId(), new Doc(DocType.RECEIPT,
                r.id(), r.docNo(), r.receiptDate(), r.branchId(), r.branchName(), r.amount()), r.allocations()));
        return out;
    }

    private static void add(Map<UUID, Receipts> out, UUID customer, Doc doc, Map<UUID, BigDecimal> allocations) {
        Receipts r = out.computeIfAbsent(customer, k -> Receipts.none());
        r.docs().add(doc);
        r.facts().add(new PaymentFact(doc.id(), doc.amount(), allocations));
    }
}

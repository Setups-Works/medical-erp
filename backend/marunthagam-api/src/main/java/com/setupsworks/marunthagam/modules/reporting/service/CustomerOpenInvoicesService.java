package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.payment.api.CustomerOpenInvoices;
import com.setupsworks.marunthagam.modules.sales.api.SalesLedgerSource;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerOpenInvoices} from the same maths as the Customer outstanding page. */
@Service
class CustomerOpenInvoicesService implements CustomerOpenInvoices {

    private final CustomerOutstandingService outstanding;
    private final SalesLedgerSource invoices;

    CustomerOpenInvoicesService(@Lazy CustomerOutstandingService outstanding, SalesLedgerSource invoices) {
        this.outstanding = outstanding;
        this.invoices = invoices;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Open> openInvoices(UUID tenantId, UUID customerId) {
        // Opening bills and interest notes are owed too, but a receipt can only name a sales invoice.
        Set<UUID> posted = invoices.postedInvoices(tenantId, customerId).stream().map(SalesLedgerSource.LedgerInvoice::id)
                .collect(Collectors.toSet());
        return outstanding.compute(customerId, null, null, 0, Integer.MAX_VALUE).invoices().stream()
                .filter(i -> posted.contains(i.docId()))
                .map(i -> new Open(i.docId(), i.branchId(), i.docNo(), i.docDate(), i.dueDate(), new BigDecimal(i.openAmount())))
                .toList();
    }
}

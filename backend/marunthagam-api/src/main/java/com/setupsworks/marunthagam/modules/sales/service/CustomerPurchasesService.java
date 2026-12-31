package com.setupsworks.marunthagam.modules.sales.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.CustomerPurchases;
import com.setupsworks.marunthagam.modules.sales.repository.CustomerPurchaseQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerPurchases} over {@link CustomerPurchaseQueries}. No permission check: the caller's module does that. */
@Service
class CustomerPurchasesService implements CustomerPurchases {

    private final CustomerPurchaseQueries queries;

    CustomerPurchasesService(CustomerPurchaseQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public BillTotals totals(UUID tenantId, UUID customerId, Collection<UUID> branchIds) {
        return queries.totals(tenantId, customerId, branchIds);
    }

    @Override
    @Transactional(readOnly = true)
    public BillPage bills(UUID tenantId, UUID customerId, Collection<UUID> branchIds, LocalDate from, LocalDate to,
            int offset, int limit) {
        return queries.bills(tenantId, customerId, branchIds, from, to, offset, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> invoiceIds(UUID tenantId, UUID customerId, Collection<UUID> branchIds) {
        return queries.invoiceIds(tenantId, customerId, branchIds);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchasedItem> purchasedItems(UUID tenantId, UUID customerId, Collection<UUID> branchIds,
            LocalDate from, LocalDate to) {
        return queries.purchasedItems(tenantId, customerId, branchIds, from, to);
    }
}

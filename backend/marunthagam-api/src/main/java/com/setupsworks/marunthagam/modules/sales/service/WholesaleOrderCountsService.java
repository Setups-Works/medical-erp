package com.setupsworks.marunthagam.modules.sales.service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.sales.api.DashboardCount;
import com.setupsworks.marunthagam.modules.sales.api.WholesaleOrderCounts;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderStatus;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderRepository.StatusCount;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales orders by status for the Wholesale dashboard (DSH-03): every status of the lifecycle, zero included, in
 * lifecycle order. No permission check: the dashboard checks its own.
 */
@Service
class WholesaleOrderCountsService implements WholesaleOrderCounts {

    private final SalesOrderRepository store;

    WholesaleOrderCountsService(SalesOrderRepository store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DashboardCount> byStatus(UUID tenantId) {
        Map<SalesOrderStatus, Long> counts = store.countByStatus(tenantId).stream()
                .collect(Collectors.toMap(StatusCount::getStatus, StatusCount::getOrders));
        return Arrays.stream(SalesOrderStatus.values())
                .map(s -> new DashboardCount(s.name(), s.label(), counts.getOrDefault(s, 0L))).toList();
    }
}

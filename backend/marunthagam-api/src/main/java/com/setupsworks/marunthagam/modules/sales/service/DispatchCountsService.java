package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.DashboardCount;
import com.setupsworks.marunthagam.modules.sales.api.DispatchCounts;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deliveries by stage for the Wholesale dashboard (DSH-03): parcels still to dispatch (every packed challan, whatever
 * its date), and the ones dispatched and delivered today in India time. Every stage, zero included, in order. No
 * permission check: the dashboard checks its own.
 */
@Service
class DispatchCountsService implements DispatchCounts {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final DeliveryChallanRepository challans;

    DispatchCountsService(DeliveryChallanRepository challans) {
        this.challans = challans;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DashboardCount> byStage(UUID tenantId, LocalDate today) {
        Instant start = today.atStartOfDay(BUSINESS_ZONE).toInstant();
        Instant end = today.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();
        DeliveryChallanRepository.StageCounts counts = challans.countStages(tenantId, start, end);
        return List.of(new DashboardCount("TO_DISPATCH", "To dispatch", counts.getToDispatch()),
                new DashboardCount("DISPATCHED", "Dispatched today", counts.getDispatched()),
                new DashboardCount("DELIVERED", "Delivered today", counts.getDelivered()));
    }
}

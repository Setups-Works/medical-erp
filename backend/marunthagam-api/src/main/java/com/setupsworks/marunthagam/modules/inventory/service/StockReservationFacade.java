package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.inventory.repository.StockReservationStore;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What sales calls to reserve and release stock for its documents (INV-17). Joins the caller's transaction; the caller audits. */
@Service
class StockReservationFacade implements StockReservations {

    private final StockReservationStore store;
    private final Clock clock;

    StockReservationFacade(StockReservationStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void reserve(UUID tenantId, UUID branchId, String sourceType, UUID sourceId, String reference, List<Claim> claims, UUID userId) {
        Map<UUID, BigDecimal> perItem = new LinkedHashMap<>();
        for (Claim c : claims) {
            if (c.qty() != null && c.qty().signum() > 0) {
                perItem.merge(c.itemId(), c.qty(), BigDecimal::add);
            }
        }
        store.releaseSource(tenantId, sourceType, sourceId, "Replaced", userId, clock.instant());
        String ref = reference == null || reference.isBlank() ? null : reference.length() > 200 ? reference.substring(0, 200) : reference;
        perItem.forEach((item, qty) -> store.insert(Uuids.v7(), tenantId, branchId, item, qty, sourceType, sourceId, ref, null, null, userId, clock.instant()));
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal reservedQty(UUID tenantId, UUID branchId, UUID itemId) {
        return store.reserved(tenantId, java.time.LocalDate.now(clock.withZone(java.time.ZoneId.of("Asia/Kolkata"))), branchId, itemId);
    }

    @Override
    @Transactional
    public void release(UUID tenantId, String sourceType, UUID sourceId, String reason, UUID userId) {
        store.releaseSource(tenantId, sourceType, sourceId, reason, userId, clock.instant());
    }
}

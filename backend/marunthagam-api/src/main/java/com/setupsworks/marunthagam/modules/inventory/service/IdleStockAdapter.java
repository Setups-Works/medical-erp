package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.IdleStock;
import com.setupsworks.marunthagam.modules.inventory.repository.NonMovingQueries;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** {@link IdleStock} with the same query and thresholds as {@link NonMovingService}, so both reports agree. */
@Component
class IdleStockAdapter implements IdleStock {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final NonMovingQueries store;
    private final NonMovingProperties rules;
    private final Clock clock;

    IdleStockAdapter(NonMovingQueries store, NonMovingProperties rules, Clock clock) {
        this.store = store;
        this.rules = rules;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Idle> idle(UUID tenantId, Collection<UUID> branchIds, int limit) {
        Instant now = clock.instant();
        return store.page(tenantId, now.minus(rules.deadDays(), ChronoUnit.DAYS), now.minus(rules.slowWindowDays(), ChronoUnit.DAYS), rules.slowWindowDays(), rules.slowCoverDays(),
                new NonMovingQueries.Filter(branchIds, null, null), 0, limit).stream().map(r -> new Idle(r.branchId(), r.branchName(), r.itemId(), r.itemCode(), r.itemName(), r.classification(), r.onHand(),
                        r.value(), r.lastSale() == null ? null : r.lastSale().atZone(INDIA).toLocalDate())).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OnShelf> onShelf(UUID tenantId, Collection<UUID> branchIds) {
        return store.onShelf(tenantId, branchIds);
    }
}

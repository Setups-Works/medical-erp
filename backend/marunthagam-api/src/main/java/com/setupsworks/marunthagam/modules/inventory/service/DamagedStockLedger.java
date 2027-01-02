package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.api.DamagedStock;
import com.setupsworks.marunthagam.modules.inventory.domain.DamagedStockMovement;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockBalanceRepository.OnHand;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockBalanceRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.DamagedStockMovementRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link DamagedStock}: an insert-only movement and its balance, always together. The document that calls this is the audited record. */
@Service
class DamagedStockLedger implements DamagedStock {

    private final DamagedStockMovementRepository movements;
    private final DamagedStockBalanceRepository balances;
    private final Clock clock;

    DamagedStockLedger(DamagedStockMovementRepository movements, DamagedStockBalanceRepository balances, Clock clock) {
        this.movements = movements;
        this.balances = balances;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> onHand(UUID tenantId, Collection<UUID> batchIds) {
        if (batchIds.isEmpty()) {
            return Map.of();
        }
        return balances.findOnHand(tenantId, batchIds).stream().collect(Collectors.toMap(OnHand::getBatchId, OnHand::getQty));
    }

    /** An approved adjustment with the damage reason: the goods left the shelf and are now here. */
    @Transactional(propagation = Propagation.MANDATORY)
    void writtenOff(UUID tenantId, UUID branchId, UUID adjustmentId, List<Line> lines, UUID userId) {
        moveAll(tenantId, branchId, "WRITTEN_OFF", adjustmentId, lines, false, userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void fromCustomer(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId) {
        moveAll(tenantId, branchId, "CUSTOMER_RETURN", returnId, lines, false, userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void toSupplier(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId) {
        moveAll(tenantId, branchId, "SUPPLIER_RETURN", returnId, lines, true, userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void destroyed(UUID tenantId, UUID branchId, UUID destructionId, List<Line> lines, UUID userId) {
        moveAll(tenantId, branchId, "DESTROYED", destructionId, lines, true, userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void destructionCancelled(UUID tenantId, UUID branchId, UUID destructionId, List<Line> lines, UUID userId) {
        moveAll(tenantId, branchId, "DESTROY_CANCELLED", destructionId, lines, false, userId);
    }

    private void moveAll(UUID tenantId, UUID branchId, String kind, UUID sourceId, List<Line> lines, boolean out, UUID userId) {
        // Batch order, so two documents touching the same batches can't deadlock.
        for (Line l : lines.stream().sorted(Comparator.comparing(Line::batchId)).toList()) {
            move(tenantId, branchId, l.batchId(), out ? l.qty().negate() : l.qty(), kind, sourceId, l.lineId(), null, null, userId);
        }
    }

    /** One movement and the balance; returns the movement id. */
    UUID move(UUID tenantId, UUID branchId, UUID batchId, BigDecimal change, String kind, UUID sourceId, UUID lineId, String note, UUID key, UUID userId) {
        Instant now = clock.instant();
        int changed = change.signum() > 0 ? balances.add(tenantId, branchId, batchId, change, now)
                : balances.take(tenantId, branchId, batchId, change.negate(), now);
        if (changed != 1) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_DAMAGED_NOT_ENOUGH", "There isn't that much of this batch in damaged stock.")
                    .setProperty("batchId", batchId.toString());
        }
        return movements.save(new DamagedStockMovement(tenantId, branchId, batchId, change, kind, sourceId, lineId, note, key, now, userId)).getId();
    }
}

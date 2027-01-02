package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.ManufacturerStock;
import com.setupsworks.marunthagam.modules.inventory.repository.ManufacturerStockQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ManufacturerStock} over the stock ledger. */
@Service
@Transactional(readOnly = true)
class ManufacturerStockService implements ManufacturerStock {

    private final ManufacturerStockQueries store;

    ManufacturerStockService(ManufacturerStockQueries store) {
        this.store = store;
    }

    @Override
    public List<Row> rows(UUID tenantId, UUID branchId, LocalDate today, int nearDays) {
        return store.rows(tenantId, branchId, today, today.plusDays(nearDays));
    }
}

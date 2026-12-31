package com.setupsworks.marunthagam.modules.tenancy.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Fills a new practice company (AUT-12) with the sample data one module owns. Each module implements it for its own
 * tables; {@code @Order} puts taxes before medicines and medicines before stock. Runs in the one transaction that makes
 * the company, outside row-level security, so every write names {@link Company#tenantId()}.
 */
public interface PracticeSeeder {

    void seed(Company company);

    /** {@code from} is the first day of its books; {@code by} the person who started practice. */
    record Company(UUID tenantId, UUID branchId, String stateCode, LocalDate from, UUID by, Instant now, List<Item> items,
            List<Party> parties) {
    }

    record Item(UUID id, String code, String name, String composition, String manufacturer, String hsnCode, BigDecimal gstRate,
            String packType, BigDecimal packQuantity, String packLabel, String barcode, BigDecimal mrp,
            BigDecimal purchaseRate, String batchNo, LocalDate expiry, BigDecimal openingQty) {
    }

    record Party(UUID id, String code, String type, String name, Integer creditDays) {
    }
}

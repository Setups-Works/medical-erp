package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The last check before a sale takes stock, whatever screen it came from: a blocked, recalled, expired or prohibited
 * batch never leaves by a sale. Returning it to the supplier or writing it off goes another way and stays possible.
 */
@Component
class SaleBatchGuard {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private record Facts(UUID id, UUID itemId, String batchNo, LocalDate expiry, String status) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final ProhibitedStock prohibited;
    private final Clock clock;

    SaleBatchGuard(NamedParameterJdbcTemplate jdbc, ProhibitedStock prohibited, Clock clock) {
        this.jdbc = jdbc;
        this.prohibited = prohibited;
        this.clock = clock;
    }

    /**
     * {@code checkExpiry} false: the counter already checked the expiry on the day the bill was issued, which for a bill
     * kept offline is not today.
     */
    void check(UUID tenantId, UUID branchId, Collection<UUID> batchIds, boolean checkExpiry) {
        if (batchIds.isEmpty()) {
            return;
        }
        // Share lock: a block recorded at the same moment either waits for this sale or is seen by it.
        List<Facts> batches = jdbc.query("""
                select id, item_id, batch_no, expiry_date, status from batch
                 where tenant_id = :tenantId and branch_id = :branchId and id in (:ids)
                 order by id for share""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId).addValue("ids", batchIds),
                (rs, n) -> new Facts(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("batch_no"), rs.getObject("expiry_date", LocalDate.class), rs.getString("status")));
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        List<ProhibitedStock.Entry> listed = prohibited.active(tenantId, batches.stream().map(Facts::itemId).distinct().toList());
        for (Facts b : batches) {
            if (!"ACTIVE".equals(b.status())) {
                throw refuse("INVENTORY_BATCH_BLOCKED", "Batch " + b.batchNo() + " is "
                        + ("RECALLED".equals(b.status()) ? "recalled" : "blocked") + ", so it can't be sold.", b.id());
            }
            if (checkExpiry && b.expiry().isBefore(today)) {
                throw refuse("INVENTORY_BATCH_EXPIRED", "Batch " + b.batchNo() + " has expired, so it can't be sold.", b.id());
            }
            ProhibitedStock.covering(listed, b.itemId(), b.batchNo()).ifPresent(e -> {
                throw refuse("INVENTORY_ITEM_PROHIBITED", e.itemName() + " " + e.reason() + ", so it can't be sold.", b.id());
            });
        }
    }

    private static MarunthagamException refuse(String code, String message, UUID batchId) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message)
                .setProperty("batchId", batchId.toString());
    }
}

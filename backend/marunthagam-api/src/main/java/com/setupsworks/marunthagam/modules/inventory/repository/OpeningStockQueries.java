package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** What the opening stock import looks up. The stock itself is written by the {@link StockLedger}. */
@Repository
public class OpeningStockQueries {

    private final NativeSql db;

    OpeningStockQueries(NativeSql db) {
        this.db = db;
    }

    public UUID itemByCode(UUID tenantId, String code) {
        return one("select id from item where tenant_id = :tenantId and lower(code) = :code and is_active",
                SqlValues.of("tenantId", tenantId).and("code", code.toLowerCase(java.util.Locale.ROOT)));
    }

    /** The medicine's pack and loose units; either may be null. */
    public record Units(UUID packUnitId, UUID looseUnitId) {
    }

    public Units units(UUID tenantId, UUID itemId) {
        return db.one("select pack_unit_id, loose_unit_id from item where tenant_id = :tenantId and id = :id",
                SqlValues.of("tenantId", tenantId).and("id", itemId),
                row -> new Units(row.uuid(0), row.uuid(1)));
    }

    public UUID branchByCode(UUID tenantId, String code) {
        return one("select id from branch where tenant_id = :tenantId and upper(code) = :code and is_active",
                SqlValues.of("tenantId", tenantId).and("code", code.toUpperCase(java.util.Locale.ROOT)));
    }

    /** The only branch when there is exactly one, else null. */
    public UUID onlyBranch(UUID tenantId) {
        List<UUID> ids = db.list("select id from branch where tenant_id = :tenantId and is_active limit 2",
                SqlValues.of("tenantId", tenantId), row -> row.uuid(0));
        return ids.size() == 1 ? ids.get(0) : null;
    }

    public boolean batchExists(UUID tenantId, UUID branchId, UUID itemId, String batchNo, LocalDate expiry,
            BigDecimal mrp) {
        return db.count("""
                select count(*) from batch where tenant_id = :tenantId and branch_id = :branchId and item_id = :itemId
                   and batch_no = :batchNo and expiry_date = :expiry and mrp = :mrp""",
                SqlValues.of("tenantId", tenantId).and("branchId", branchId)
                        .and("itemId", itemId).and("batchNo", batchNo).and("expiry", expiry)
                        .and("mrp", mrp)) > 0;
    }

    private UUID one(String sql, SqlValues p) {
        List<UUID> ids = db.list(sql, p, row -> row.uuid(0));
        return ids.isEmpty() ? null : ids.get(0);
    }
}

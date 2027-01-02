package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlValues;
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup;

import org.springframework.stereotype.Repository;

@Repository
class BatchLookupQueries implements BatchLookup {

    private final NativeSql db;

    BatchLookupQueries(NativeSql db) {
        this.db = db;
    }

    @Override
    public List<BatchRef> find(UUID tenantId, Collection<UUID> batchIds) {
        if (batchIds.isEmpty()) {
            return List.of();
        }
        return db.list("""
                select b.id, b.branch_id, b.item_id, b.batch_no, b.expiry_date, coalesce(s.qty, 0) as qty
                  from batch b
                  left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
                 where b.tenant_id = :tenantId and b.id in (:ids)""",
                SqlValues.of("tenantId", tenantId).and("ids", batchIds),
                row -> new BatchRef(row.uuid("id"), row.uuid("branch_id"),
                        row.uuid("item_id"), row.text("batch_no"),
                        row.day("expiry_date"), row.decimal("qty")));
    }
}

package com.setupsworks.marunthagam.modules.inventory.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class BatchLookupStore implements BatchLookup {

    private final NamedParameterJdbcTemplate jdbc;

    BatchLookupStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<BatchRef> find(UUID tenantId, Collection<UUID> batchIds) {
        if (batchIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                select b.id, b.branch_id, b.item_id, b.batch_no, b.expiry_date, coalesce(s.qty, 0) as qty
                  from batch b
                  left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
                 where b.tenant_id = :tenantId and b.id in (:ids)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", batchIds),
                (rs, n) -> new BatchRef(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getObject("item_id", UUID.class), rs.getString("batch_no"),
                        rs.getObject("expiry_date", LocalDate.class), rs.getBigDecimal("qty")));
    }
}

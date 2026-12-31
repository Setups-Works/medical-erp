package com.setupsworks.marunthagam.modules.purchase.repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code supplier_import_mapping} and {@code supplier_item_map}, under the RLS tenant. */
@Repository
public class SupplierImportStore {

    public record ItemCode(String supplierCode, UUID itemId) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    SupplierImportStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> columns(UUID tenantId, UUID supplierId) {
        return jdbc.queryForList(
                "select columns::text from supplier_import_mapping where tenant_id = :tenantId and party_id = :party",
                scope(tenantId, supplierId), String.class).stream().findFirst();
    }

    public List<ItemCode> items(UUID tenantId, UUID supplierId) {
        return jdbc.query("""
                select supplier_code, item_id from supplier_item_map
                 where tenant_id = :tenantId and party_id = :party order by supplier_code""",
                scope(tenantId, supplierId),
                (rs, n) -> new ItemCode(rs.getString("supplier_code"), rs.getObject("item_id", UUID.class)));
    }

    public void saveColumns(UUID tenantId, UUID supplierId, String columnsJson, UUID by, Instant now) {
        jdbc.update("""
                insert into supplier_import_mapping (tenant_id, party_id, columns, created_at, created_by, updated_at,
                                                     updated_by)
                values (:tenantId, :party, cast(:columns as jsonb), :now, :by, :now, :by)
                on conflict (tenant_id, party_id) do update set columns = excluded.columns,
                       updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                       version = supplier_import_mapping.version + 1""",
                scope(tenantId, supplierId).addValue("columns", columnsJson).addValue("by", by, Types.OTHER)
                        .addValue("now", Timestamp.from(now)));
    }

    public void saveItem(UUID tenantId, UUID supplierId, ItemCode item, UUID by, Instant now) {
        jdbc.update("""
                insert into supplier_item_map (tenant_id, party_id, supplier_code, item_id, created_at, created_by,
                                               updated_at, updated_by)
                values (:tenantId, :party, :code, :item, :now, :by, :now, :by)
                on conflict (tenant_id, party_id, supplier_code) do update set item_id = excluded.item_id,
                       updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                       version = supplier_item_map.version + 1""",
                scope(tenantId, supplierId).addValue("code", item.supplierCode()).addValue("item", item.itemId())
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    private static MapSqlParameterSource scope(UUID tenantId, UUID supplierId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("party", supplierId);
    }
}

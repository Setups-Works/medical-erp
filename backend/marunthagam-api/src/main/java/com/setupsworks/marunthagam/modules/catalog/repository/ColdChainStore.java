package com.setupsworks.marunthagam.modules.catalog.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Medicines whose storage condition is cold chain (INV-14). Plain JDBC under the caller's RLS. */
@Repository
public class ColdChainStore {

    public record Row(UUID id, String code, String name, String manufacturerName, String dosageForm,
            UUID storageConditionId, String storageName, BigDecimal minTempC, BigDecimal maxTempC, boolean active) {
    }

    public record Page(List<Row> rows, long total) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ColdChainStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Page page(UUID tenantId, String search, UUID storageConditionId, boolean includeInactive, int offset,
            int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("offset", offset)
                .addValue("limit", limit);
        String where = " where i.tenant_id = :tenantId and s.cold_chain"
                + (includeInactive ? "" : " and i.is_active")
                + (storageConditionId == null ? "" : " and s.id = :storage");
        p.addValue("storage", storageConditionId);
        if (search != null) {
            where += " and (lower(i.name) like :q escape '\\' or lower(coalesce(i.code, '')) like :q escape '\\')";
            p.addValue("q", "%" + search.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        String from = " from item i join storage_condition s on s.id = i.storage_condition_id and s.tenant_id = i.tenant_id"
                + " left join manufacturer m on m.id = i.manufacturer_id and m.tenant_id = i.tenant_id";
        Long total = jdbc.queryForObject("select count(*)" + from + where, p, Long.class);
        List<Row> rows = jdbc.query("""
                select i.id, i.code, i.name, m.name as manufacturer_name, i.dosage_form, s.id as storage_id,
                       s.name as storage_name, s.min_temp_c, s.max_temp_c, i.is_active""" + from + where
                + " order by lower(s.name), lower(i.name), i.id offset :offset limit :limit", p,
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getString("manufacturer_name"), rs.getString("dosage_form"),
                        rs.getObject("storage_id", UUID.class), rs.getString("storage_name"),
                        rs.getBigDecimal("min_temp_c"), rs.getBigDecimal("max_temp_c"), rs.getBoolean("is_active")));
        return new Page(rows, total == null ? 0 : total);
    }
}

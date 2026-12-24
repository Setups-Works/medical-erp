package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read side of a medicine's identity, control and tax fields (CAT-25, CAT-02, CAT-14) with the names of what it points
 * at, plus the platform lists behind its department and nature. Plain JDBC under the caller's RLS tenant.
 */
@Repository
public class ItemProfileQueries {

    public record Named(UUID id, String name) {
    }

    public record UnitRef(UUID id, String code, String name) {
    }

    /** The stored extras with the names of the category, class, storage condition and units, and the HSN. */
    public record Profile(ItemStore.Extras extras, String hsnCode, Named category, Named therapeuticClass,
            Named storageCondition, UnitRef packUnit, UnitRef looseUnit) {
    }

    /** A code of a platform list with its label. */
    public record Option(String code, String label) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ItemProfileQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Profile> find(UUID tenantId, UUID itemId) {
        return jdbc.query("""
                select i.department, i.nature, i.category_id, c.name as category_name, i.therapeutic_class_id,
                       t.name as class_name, i.storage_condition_id, s.name as storage_name, i.pack_unit_id,
                       pu.code as pack_code, pu.name as pack_name, i.loose_unit_id, lu.code as loose_code,
                       lu.name as loose_name, i.tax_rate_id, i.tax_inclusive, i.shelf_life_months, i.warranty_months,
                       i.barcode_enabled, i.batch_enabled, i.remarks, i.hsn_code
                  from item i
                  left join item_category c on c.id = i.category_id and c.tenant_id = i.tenant_id
                  left join item_category t on t.id = i.therapeutic_class_id and t.tenant_id = i.tenant_id
                  left join storage_condition s on s.id = i.storage_condition_id and s.tenant_id = i.tenant_id
                  left join unit pu on pu.id = i.pack_unit_id and pu.tenant_id = i.tenant_id
                  left join unit lu on lu.id = i.loose_unit_id and lu.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and i.id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", itemId), (rs, n) -> {
                    UUID categoryId = rs.getObject("category_id", UUID.class);
                    UUID classId = rs.getObject("therapeutic_class_id", UUID.class);
                    UUID storageId = rs.getObject("storage_condition_id", UUID.class);
                    UUID packId = rs.getObject("pack_unit_id", UUID.class);
                    UUID looseId = rs.getObject("loose_unit_id", UUID.class);
                    return new Profile(new ItemStore.Extras(rs.getString("department"), rs.getString("nature"),
                            categoryId, classId, storageId, packId, looseId, rs.getObject("tax_rate_id", UUID.class),
                            rs.getBoolean("tax_inclusive"), (Integer) rs.getObject("shelf_life_months"),
                            (Integer) rs.getObject("warranty_months"), rs.getBoolean("barcode_enabled"),
                            rs.getBoolean("batch_enabled"), rs.getString("remarks")),
                            rs.getString("hsn_code"),
                            categoryId == null ? null : new Named(categoryId, rs.getString("category_name")),
                            classId == null ? null : new Named(classId, rs.getString("class_name")),
                            storageId == null ? null : new Named(storageId, rs.getString("storage_name")),
                            packId == null ? null : new UnitRef(packId, rs.getString("pack_code"), rs.getString("pack_name")),
                            looseId == null ? null : new UnitRef(looseId, rs.getString("loose_code"), rs.getString("loose_name")));
                }).stream().findFirst();
    }

    /** The active codes of a platform list (item_department, item_nature) in list order. */
    public List<Option> list(String listCode) {
        return jdbc.query("""
                select code, label from lookup_option where list_code = :list and active order by sort_order, code""",
                new MapSqlParameterSource("list", listCode),
                (rs, n) -> new Option(rs.getString("code"), rs.getString("label")));
    }
}

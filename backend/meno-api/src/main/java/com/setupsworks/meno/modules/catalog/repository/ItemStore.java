package com.setupsworks.meno.modules.catalog.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.meno.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Write side of one medicine (Edit medicine, CAT-01): read it with its version, update it under optimistic locking,
 * and find or add its manufacturer. Plain JDBC like {@link ItemQueries}; runs under the caller's RLS tenant and
 * filters on {@code tenant_id} as well.
 */
@Repository
public class ItemStore {

    /** The editable values of an item, as stored. */
    public record Values(String code, String name, String printName, String brand, String genericName,
            String composition, UUID manufacturerId, String dosageForm, String packType, BigDecimal packQuantity,
            String packLabel, String schedule, Boolean rxRequired, String hsnCode, boolean active) {
    }

    public record Detail(UUID id, Values values, String manufacturerName, String source, Instant createdAt,
            Instant updatedAt, long version) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ItemStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code forUpdate} locks the row for the rest of the transaction (the update compares versions under it). */
    public Optional<Detail> find(UUID tenantId, UUID id, boolean forUpdate) {
        String sql = """
                select i.id, i.code, i.name, i.print_name, i.brand, i.generic_name, i.composition, i.manufacturer_id,
                       m.name as manufacturer_name, i.dosage_form, i.pack_type, i.pack_quantity, i.pack_label,
                       i.schedule, i.rx_required, i.hsn_code, i.is_active, i.source, i.created_at, i.updated_at,
                       i.version
                  from item i left join manufacturer m on m.id = i.manufacturer_id
                 where i.tenant_id = :tenantId and i.id = :id""" + (forUpdate ? " for update of i" : "");
        List<Detail> rows = jdbc.query(sql, new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> new Detail(rs.getObject("id", UUID.class),
                        new Values(rs.getString("code"), rs.getString("name"), rs.getString("print_name"),
                                rs.getString("brand"), rs.getString("generic_name"), rs.getString("composition"),
                                rs.getObject("manufacturer_id", UUID.class), rs.getString("dosage_form"),
                                rs.getString("pack_type"), rs.getBigDecimal("pack_quantity"),
                                rs.getString("pack_label"), rs.getString("schedule"),
                                (Boolean) rs.getObject("rx_required"), rs.getString("hsn_code"),
                                rs.getBoolean("is_active")),
                        rs.getString("manufacturer_name"), rs.getString("source"),
                        rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(),
                        rs.getLong("version")));
        return rows.stream().findFirst();
    }

    /** True when another item of the tenant already has this code (case-insensitive, like ux_item_tenant_code). */
    public boolean codeTaken(UUID tenantId, String code, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from item where tenant_id = :tenantId and lower(code) = lower(:code)
                                                     and id <> :id)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", code).addValue("id", exceptId),
                Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /** Writes the values and bumps the version; the caller has locked the row and checked the version. */
    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update item set code = :code, name = :name, print_name = :printName, brand = :brand,
                       generic_name = :genericName, composition = :composition, manufacturer_id = :manufacturerId,
                       dosage_form = :dosageForm, pack_type = :packType, pack_quantity = :packQuantity,
                       pack_label = :packLabel, schedule = :schedule, rx_required = :rxRequired, hsn_code = :hsnCode,
                       is_active = :active, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                        .addValue("code", v.code()).addValue("name", v.name()).addValue("printName", v.printName())
                        .addValue("brand", v.brand()).addValue("genericName", v.genericName())
                        .addValue("composition", v.composition()).addValue("manufacturerId", v.manufacturerId())
                        .addValue("dosageForm", v.dosageForm()).addValue("packType", v.packType())
                        .addValue("packQuantity", v.packQuantity()).addValue("packLabel", v.packLabel())
                        .addValue("schedule", v.schedule()).addValue("rxRequired", v.rxRequired())
                        .addValue("hsnCode", v.hsnCode()).addValue("active", v.active())
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public record Manufacturer(UUID id, String name, boolean created) {
    }

    /**
     * The tenant's manufacturer with this name (ignoring case), added when there is none. {@code on conflict} on the
     * unique index makes two people adding the same new maker at once end with one row.
     */
    public Manufacturer findOrAddManufacturer(UUID tenantId, String name, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        int inserted = jdbc.update("""
                insert into manufacturer (id, tenant_id, name, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :now, :userId, :now, :userId)
                on conflict (tenant_id, lower(name)) do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("name", name)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        if (inserted == 1) {
            return new Manufacturer(id, name, true);
        }
        return jdbc.queryForObject("""
                select id, name from manufacturer where tenant_id = :tenantId and lower(name) = lower(:name)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("name", name),
                (rs, n) -> new Manufacturer(rs.getObject("id", UUID.class), rs.getString("name"), false));
    }

    /** Every active manufacturer of the tenant, by name (the form offers all of them, not only those in use). */
    public List<ItemQueries.Named> activeManufacturers(UUID tenantId) {
        return jdbc.query("""
                select id, name from manufacturer where tenant_id = :tenantId and is_active
                 order by lower(name), id""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new ItemQueries.Named(rs.getObject("id", UUID.class), rs.getString("name")));
    }
}

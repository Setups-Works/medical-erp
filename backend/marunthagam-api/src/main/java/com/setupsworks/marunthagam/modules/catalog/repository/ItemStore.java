package com.setupsworks.marunthagam.modules.catalog.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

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
            String packLabel, String schedule, Boolean rxRequired, String hsnCode, boolean active, String marketedBy) {
    }

    /** The discontinued flag (CAT-28): the date, the reason and the replacement (id and name), if one was chosen. */
    public record Discontinuation(LocalDate at, String reason, UUID replacementId, String replacementName) {
    }

    /**
     * {@code discontinuation} is null while the medicine is not discontinued; {@code mergedIntoId} / {@code mergedIntoName} /
     * {@code mergedAt} are set once the item was merged away.
     */
    public record Detail(UUID id, Values values, String manufacturerName, String source, Discontinuation discontinuation,
            Instant createdAt, Instant updatedAt, long version, UUID mergedIntoId, String mergedIntoName, Instant mergedAt,
            Groups groups) {
    }

    /** The masters a medicine is filed under; each is null when not set. */
    public record Groups(ItemProfileQueries.Named category, ItemProfileQueries.Named therapeuticClass,
            ItemProfileQueries.UnitRef packUnit) {

        public static final Groups NONE = new Groups(null, null, null);
    }

    /** A possible replacement, as the rule needs to see it. */
    public record Candidate(UUID id, String name, boolean active, boolean discontinued) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ItemStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code forUpdate} locks the row for the rest of the transaction (the update compares versions under it). */
    public Optional<Detail> find(UUID tenantId, UUID id, boolean forUpdate) {
        String sql = """
                select i.id, i.code, i.name, i.print_name, i.marketed_by, i.brand, i.generic_name, i.composition, i.manufacturer_id,
                       m.name as manufacturer_name, i.dosage_form, i.pack_type, i.pack_quantity, i.pack_label,
                       i.schedule, i.rx_required, i.hsn_code, i.is_active, i.source, i.created_at, i.updated_at,
                       i.version, i.discontinued_at, i.discontinued_reason, i.replacement_item_id,
                       r.name as replacement_name, i.merged_into_id, s.name as merged_into_name, i.merged_at,
                       i.category_id, gc.name as category_name, i.therapeutic_class_id, gt.name as class_name,
                       i.pack_unit_id, pu.code as pack_code, pu.name as pack_name
                  from item i left join manufacturer m on m.id = i.manufacturer_id
                               left join item r on r.id = i.replacement_item_id and r.tenant_id = i.tenant_id
                               left join item s on s.id = i.merged_into_id and s.tenant_id = i.tenant_id
                               left join item_category gc on gc.id = i.category_id and gc.tenant_id = i.tenant_id
                               left join item_category gt on gt.id = i.therapeutic_class_id and gt.tenant_id = i.tenant_id
                               left join unit pu on pu.id = i.pack_unit_id and pu.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and i.id = :id""" + (forUpdate ? " for update of i" : "");
        List<Detail> rows = jdbc.query(sql, new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> new Detail(rs.getObject("id", UUID.class),
                        new Values(rs.getString("code"), rs.getString("name"), rs.getString("print_name"),
                                rs.getString("brand"), rs.getString("generic_name"), rs.getString("composition"),
                                rs.getObject("manufacturer_id", UUID.class), rs.getString("dosage_form"),
                                rs.getString("pack_type"), rs.getBigDecimal("pack_quantity"),
                                rs.getString("pack_label"), rs.getString("schedule"),
                                (Boolean) rs.getObject("rx_required"), rs.getString("hsn_code"),
                                rs.getBoolean("is_active"), rs.getString("marketed_by")),
                        rs.getString("manufacturer_name"), rs.getString("source"),
                        rs.getObject("discontinued_at", LocalDate.class) == null ? null
                                : new Discontinuation(rs.getObject("discontinued_at", LocalDate.class),
                                        rs.getString("discontinued_reason"),
                                        rs.getObject("replacement_item_id", UUID.class),
                                        rs.getString("replacement_name")),
                        rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(),
                        rs.getLong("version"), rs.getObject("merged_into_id", UUID.class),
                        rs.getString("merged_into_name"),
                        rs.getTimestamp("merged_at") == null ? null : rs.getTimestamp("merged_at").toInstant(),
                        new Groups(named(rs.getObject("category_id", UUID.class), rs.getString("category_name")),
                                named(rs.getObject("therapeutic_class_id", UUID.class), rs.getString("class_name")),
                                rs.getObject("pack_unit_id", UUID.class) == null ? null
                                        : new ItemProfileQueries.UnitRef(rs.getObject("pack_unit_id", UUID.class),
                                                rs.getString("pack_code"), rs.getString("pack_name")))));
        return rows.stream().findFirst();
    }

    private static ItemProfileQueries.Named named(UUID id, String name) {
        return id == null ? null : new ItemProfileQueries.Named(id, name);
    }

    /** Files the medicine under these masters; called with {@link #update}, which bumps the version. */
    public void updateGroups(UUID tenantId, UUID id, Groups g) {
        jdbc.update("""
                update item set category_id = :categoryId, therapeutic_class_id = :classId, pack_unit_id = :packUnitId
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                        .addValue("categoryId", g.category() == null ? null : g.category().id())
                        .addValue("classId", g.therapeuticClass() == null ? null : g.therapeuticClass().id())
                        .addValue("packUnitId", g.packUnit() == null ? null : g.packUnit().id()));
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
                update item set code = :code, name = :name, print_name = :printName, marketed_by = :marketedBy, brand = :brand,
                       generic_name = :genericName, composition = :composition, manufacturer_id = :manufacturerId,
                       dosage_form = :dosageForm, pack_type = :packType, pack_quantity = :packQuantity,
                       pack_label = :packLabel, schedule = :schedule, rx_required = :rxRequired, hsn_code = :hsnCode,
                       is_active = :active, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                        .addValue("code", v.code()).addValue("name", v.name()).addValue("printName", v.printName()).addValue("marketedBy", v.marketedBy())
                        .addValue("brand", v.brand()).addValue("genericName", v.genericName())
                        .addValue("composition", v.composition()).addValue("manufacturerId", v.manufacturerId())
                        .addValue("dosageForm", v.dosageForm()).addValue("packType", v.packType())
                        .addValue("packQuantity", v.packQuantity()).addValue("packLabel", v.packLabel())
                        .addValue("schedule", v.schedule()).addValue("rxRequired", v.rxRequired())
                        .addValue("hsnCode", v.hsnCode()).addValue("active", v.active())
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** Makes the item inactive and points it at the survivor; the caller locked the row and checked the version. */
    public void markMerged(UUID tenantId, UUID id, UUID keepId, UUID userId, Instant now) {
        jdbc.update("""
                update item set is_active = false, merged_into_id = :keepId, merged_at = :now, merged_by = :userId,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("keepId", keepId)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** New version for the survivor of a merge, so a stale read of it can't be saved over the merge. */
    public void touch(UUID tenantId, UUID id, UUID userId, Instant now) {
        jdbc.update("""
                update item set updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public record Manufacturer(UUID id, String name, boolean created) {
    }

    /**
     * The tenant's manufacturer with this name (ignoring case), added when there is none. {@code on conflict} on the
     * unique index makes two people adding the same new maker at once end with one row.
     */
    public Manufacturer findOrAddManufacturer(UUID tenantId, String name, UUID userId, Instant now) {
        return findOrAddCompany(tenantId, name, false, userId, now);
    }

    /** The same for the company that sells a medicine: a new one is a marketer, an existing one keeps its roles. */
    public Manufacturer findOrAddMarketer(UUID tenantId, String name, UUID userId, Instant now) {
        return findOrAddCompany(tenantId, name, true, userId, now);
    }

    private Manufacturer findOrAddCompany(UUID tenantId, String name, boolean marketer, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        int inserted = jdbc.update("""
                insert into manufacturer (id, tenant_id, name, is_manufacturer, is_marketer, created_at, created_by,
                                          updated_at, updated_by)
                values (:id, :tenantId, :name, not :marketer, :marketer, :now, :userId, :now, :userId)
                on conflict (tenant_id, lower(name)) do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("name", name)
                        .addValue("marketer", marketer).addValue("now", Timestamp.from(now)).addValue("userId", userId));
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

    /**
     * The product identity, control and tax fields added with the Add medicine page (CAT-01, CAT-02, CAT-14, CAT-25).
     * {@code department} is null for medicines added by import.
     */
    public record Extras(String department, String nature, UUID categoryId, UUID therapeuticClassId,
            UUID storageConditionId, UUID packUnitId, UUID looseUnitId, UUID taxRateId, boolean taxInclusive,
            Integer shelfLifeMonths, Integer warrantyMonths, boolean barcodeEnabled, boolean batchEnabled,
            String remarks) {

        /** What the table fills in for a medicine added without them (the import). */
        public static final Extras DEFAULT = new Extras(null, "GOODS", null, null, null, null, null, null, false, null,
                null, true, true, null);
    }

    /** Adds a medicine with the defaults for the extra fields (the import). */
    public void insert(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        insert(tenantId, id, v, Extras.DEFAULT, userId, now);
    }

    /** Adds a medicine (source MANUAL: what the pharmacy keeps itself, however it was typed or imported). */
    public void insert(UUID tenantId, UUID id, Values v, Extras x, UUID userId, Instant now) {
        jdbc.update("""
                insert into item (id, tenant_id, code, name, print_name, brand, generic_name, composition,
                                  manufacturer_id, dosage_form, pack_type, pack_quantity, pack_label, schedule,
                                  rx_required, hsn_code, is_active, marketed_by, department, nature, category_id,
                                  therapeutic_class_id, storage_condition_id, pack_unit_id, loose_unit_id, tax_rate_id,
                                  tax_inclusive, shelf_life_months, warranty_months, barcode_enabled, batch_enabled,
                                  remarks, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :code, :name, :printName, :brand, :genericName, :composition,
                        :manufacturerId, :dosageForm, :packType, :packQuantity, :packLabel, :schedule,
                        :rxRequired, :hsnCode, :active, :marketedBy, :department, :nature, :categoryId,
                        :therapeuticClassId, :storageConditionId, :packUnitId, :looseUnitId, :taxRateId,
                        :taxInclusive, :shelfLife, :warranty, :barcodeEnabled, :batchEnabled,
                        :remarks, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                        .addValue("code", v.code()).addValue("name", v.name()).addValue("printName", v.printName()).addValue("marketedBy", v.marketedBy())
                        .addValue("brand", v.brand()).addValue("genericName", v.genericName())
                        .addValue("composition", v.composition()).addValue("manufacturerId", v.manufacturerId())
                        .addValue("dosageForm", v.dosageForm()).addValue("packType", v.packType())
                        .addValue("packQuantity", v.packQuantity()).addValue("packLabel", v.packLabel())
                        .addValue("schedule", v.schedule()).addValue("rxRequired", v.rxRequired())
                        .addValue("hsnCode", v.hsnCode()).addValue("active", v.active())
                        .addValue("department", x.department()).addValue("nature", x.nature())
                        .addValue("categoryId", x.categoryId()).addValue("therapeuticClassId", x.therapeuticClassId())
                        .addValue("storageConditionId", x.storageConditionId()).addValue("packUnitId", x.packUnitId())
                        .addValue("looseUnitId", x.looseUnitId()).addValue("taxRateId", x.taxRateId())
                        .addValue("taxInclusive", x.taxInclusive()).addValue("shelfLife", x.shelfLifeMonths())
                        .addValue("warranty", x.warrantyMonths()).addValue("barcodeEnabled", x.barcodeEnabled())
                        .addValue("batchEnabled", x.batchEnabled()).addValue("remarks", x.remarks())
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** Records where a just-added medicine's values came from (item.source / source_id / source_fetched_at). */
    public void markReference(UUID tenantId, UUID id, String source, String sourceId, Instant fetchedAt) {
        jdbc.update("""
                update item set source = :source, source_id = :sourceId, source_fetched_at = :fetchedAt
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("source", source)
                        .addValue("sourceId", sourceId).addValue("fetchedAt", Timestamp.from(fetchedAt)));
    }

    /**
     * True when the tenant already has a medicine with this name (ignoring case and extra spaces) and the same pack
     * (type, quantity, label; an empty value only matches an empty one). Builder's choice, Prakalya to confirm: the
     * item table has no name rule of its own, this is what the medicine import calls "the same medicine".
     */
    public boolean namePackTaken(UUID tenantId, String name, String packType, BigDecimal packQuantity,
            String packLabel) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from item
                                where tenant_id = :tenantId
                                  and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = :name
                                  and coalesce(lower(btrim(pack_type)), '') = :packType
                                  and coalesce(pack_quantity, -1) = :packQuantity
                                  and coalesce(lower(btrim(pack_label)), '') = :packLabel)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("name", normalise(name))
                        .addValue("packType", normalise(packType))
                        .addValue("packQuantity", packQuantity == null ? BigDecimal.valueOf(-1) : packQuantity)
                        .addValue("packLabel", normalise(packLabel)), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /** Lower-case, spaces collapsed; empty for null: the same shape the SQL above compares with. */
    public static String normalise(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
    }

    public record ManufacturerRef(UUID id, String name, boolean active) {
    }

    /** The tenant's manufacturer with this name (ignoring case), active or not; never adds one. */
    public Optional<ManufacturerRef> manufacturerByName(UUID tenantId, String name) {
        return jdbc.query("""
                select id, name, is_active from manufacturer where tenant_id = :tenantId and lower(name) = lower(:name)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("name", name),
                (rs, n) -> new ManufacturerRef(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getBoolean("is_active"))).stream().findFirst();
    }

    public Optional<UUID> manufacturerOf(UUID tenantId, UUID itemId) {
        return jdbc.queryForList("select manufacturer_id from item where tenant_id = :tenantId and id = :id and manufacturer_id is not null",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", itemId), UUID.class).stream().findFirst();
    }

    public Optional<String> manufacturerName(UUID tenantId, UUID id) {
        return jdbc.queryForList("select name from manufacturer where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), String.class).stream().findFirst();
    }

    /** A medicine of this tenant as a replacement candidate; empty for an unknown id or another tenant's. */
    public Optional<Candidate> candidate(UUID tenantId, UUID id) {
        return jdbc.query("""
                select id, name, is_active, discontinued_at is not null as discontinued from item
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> new Candidate(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getBoolean("is_active"), rs.getBoolean("discontinued"))).stream().findFirst();
    }

    /** Sets (or changes) the flag and bumps the version; the caller has locked the row and checked the version. */
    public void setDiscontinuation(UUID tenantId, UUID id, LocalDate at, String reason, UUID replacementId,
            UUID userId, Instant now) {
        jdbc.update("""
                update item set discontinued_at = :at, discontinued_reason = :reason,
                       replacement_item_id = :replacementId, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("at", at)
                        .addValue("reason", reason).addValue("replacementId", replacementId)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** Clears the flag ("back in use") and bumps the version. */
    public void clearDiscontinuation(UUID tenantId, UUID id, UUID userId, Instant now) {
        jdbc.update("""
                update item set discontinued_at = null, discontinued_reason = null, replacement_item_id = null,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** True when the tenant's medicine exists and is flagged discontinued (the facade's answer). */
    public boolean isDiscontinued(UUID tenantId, UUID id) {
        Boolean flagged = jdbc.queryForObject("""
                select exists (select 1 from item where tenant_id = :tenantId and id = :id
                                                    and discontinued_at is not null)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), Boolean.class);
        return Boolean.TRUE.equals(flagged);
    }
}

package com.setupsworks.marunthagam.modules.catalog.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Bundles / kits (CAT-26): {@code item_bundle} and {@code item_bundle_line}. Plain JDBC under the caller's RLS tenant,
 * filtering on {@code tenant_id} as well. Medicines are read straight from {@code item} (same module).
 */
@Repository
public class BundleStore {

    /** What a bundle header holds; text is already tidied by the service. */
    public record Values(String code, String name, String barcode, boolean active) {
    }

    /** A component as saved: the medicine, how many go into one bundle. */
    public record Component(UUID itemId, BigDecimal qty) {
    }

    /** A component with its medicine's current state, so the screen can flag one that is no longer usable. */
    public record Line(UUID itemId, String itemName, String itemCode, boolean itemActive, boolean itemDiscontinued,
            BigDecimal qty) {
    }

    public record Row(UUID id, Values values, UUID idempotencyKey, List<Line> lines, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    /** Bundles matching a search, split by state (for the tab counts). */
    public record Counts(long active, long inactive) {
    }

    /** A medicine as a component candidate. */
    public record ItemState(UUID id, String name, String code, boolean active, boolean discontinued) {
    }

    /** An active bundle that uses a medicine. */
    public record Usage(UUID bundleId, String name, String code) {
    }

    private record Head(UUID id, Values values, UUID idempotencyKey, Instant updatedAt, long version) {
    }

    private static final String SELECT = "select b.id, b.code, b.name, b.barcode, b.is_active, b.idempotency_key, "
            + "b.updated_at, b.version from item_bundle b where b.tenant_id = :tenantId";

    private static final RowMapper<Head> HEAD = (rs, n) -> new Head(rs.getObject("id", UUID.class),
            new Values(rs.getString("code"), rs.getString("name"), rs.getString("barcode"), rs.getBoolean("is_active")),
            rs.getObject("idempotency_key", UUID.class), rs.getTimestamp("updated_at").toInstant(),
            rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    BundleStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The search matches name, code, barcode or the name of a component, case-insensitive. */
    private static String searchWhere(MapSqlParameterSource p, String q) {
        if (q == null) {
            return "";
        }
        p.addValue("q", like(q, false)).addValue("starts", like(q, true));
        return " and (lower(b.name) like :q escape '\\' or lower(b.code) like :q escape '\\'"
                + " or lower(b.barcode) like :q escape '\\' or exists (select 1 from item_bundle_line l"
                + " join item i on i.id = l.item_id and i.tenant_id = l.tenant_id"
                + " where l.bundle_id = b.id and l.tenant_id = b.tenant_id and lower(i.name) like :q escape '\\'))";
    }

    public Counts counts(UUID tenantId, String q) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId);
        String where = searchWhere(p, q);
        return jdbc.queryForObject("select count(*) filter (where b.is_active), count(*) filter (where not b.is_active)"
                + " from item_bundle b where b.tenant_id = :tenantId" + where, p,
                (rs, n) -> new Counts(rs.getLong(1), rs.getLong(2)));
    }

    /** Names starting with the search first, then by name. */
    public Page page(UUID tenantId, String q, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("offset", offset)
                .addValue("limit", limit);
        String where = searchWhere(p, q);
        if (active != null) {
            where += " and b.is_active = :active";
            p.addValue("active", active);
        }
        Long total = jdbc.queryForObject("select count(*) from item_bundle b where b.tenant_id = :tenantId" + where, p,
                Long.class);
        String order = q == null ? " order by lower(b.name), b.id"
                : " order by (lower(b.name) like :starts escape '\\') desc, lower(b.name), b.id";
        List<Head> heads = jdbc.query(SELECT + where + order + " offset :offset limit :limit", p, HEAD);
        return new Page(withLines(tenantId, heads), total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        List<Head> heads = jdbc.query(SELECT + " and b.id = :id" + (forUpdate ? " for update of b" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), HEAD);
        return withLines(tenantId, heads).stream().findFirst();
    }

    public Optional<Row> findByIdempotencyKey(UUID tenantId, UUID key) {
        return withLines(tenantId, jdbc.query(SELECT + " and b.idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("key", key), HEAD)).stream().findFirst();
    }

    private List<Row> withLines(UUID tenantId, List<Head> heads) {
        if (heads.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<Line>> byBundle = new LinkedHashMap<>();
        jdbc.query("""
                select l.bundle_id, l.item_id, i.name, i.code, i.is_active, i.discontinued_at, l.qty
                  from item_bundle_line l join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.bundle_id in (:ids)
                 order by l.bundle_id, l.line_no""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", heads.stream().map(Head::id).toList()),
                rs -> {
                    byBundle.computeIfAbsent(rs.getObject("bundle_id", UUID.class), k -> new ArrayList<>())
                            .add(new Line(rs.getObject("item_id", UUID.class), rs.getString("name"),
                                    rs.getString("code"), rs.getBoolean("is_active"),
                                    rs.getObject("discontinued_at") != null, rs.getBigDecimal("qty")));
                });
        return heads.stream().map(h -> new Row(h.id(), h.values(), h.idempotencyKey(),
                byBundle.getOrDefault(h.id(), List.of()), h.updatedAt(), h.version())).toList();
    }

    /** Active bundles whose components include the medicine (for the "used in bundles" warning). */
    public List<Usage> activeUsing(UUID tenantId, UUID itemId) {
        return jdbc.query("""
                select b.id, b.name, b.code from item_bundle b
                 where b.tenant_id = :tenantId and b.is_active
                   and exists (select 1 from item_bundle_line l where l.bundle_id = b.id and l.tenant_id = b.tenant_id
                                and l.item_id = :itemId)
                 order by lower(b.name), b.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId),
                (rs, n) -> new Usage(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("code")));
    }

    /** The medicines among {@code ids} that exist in this business (a missing id is simply absent). */
    public Map<UUID, ItemState> itemStates(UUID tenantId, Collection<UUID> ids) {
        Map<UUID, ItemState> out = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        jdbc.query("""
                select id, name, code, is_active, discontinued_at from item
                 where tenant_id = :tenantId and id in (:ids)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ids), rs -> {
                    UUID id = rs.getObject("id", UUID.class);
                    out.put(id, new ItemState(id, rs.getString("name"), rs.getString("code"),
                            rs.getBoolean("is_active"), rs.getObject("discontinued_at") != null));
                });
        return out;
    }

    public boolean nameTaken(UUID tenantId, String name, UUID exceptId) {
        return exists("lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = lower(:v)", tenantId, name, exceptId);
    }

    /** A bundle code clashes with another bundle's code or with a medicine's code (both are looked up by code). */
    public boolean codeTaken(UUID tenantId, String code, UUID exceptId) {
        if (exists("lower(code) = lower(:v)", tenantId, code, exceptId)) {
            return true;
        }
        Boolean item = jdbc.queryForObject(
                "select exists (select 1 from item where tenant_id = :tenantId and lower(code) = lower(:v))",
                new MapSqlParameterSource("tenantId", tenantId).addValue("v", code), Boolean.class);
        return Boolean.TRUE.equals(item);
    }

    /** A barcode clashes with another bundle's or with any medicine's barcode (a scan must find one thing). */
    public boolean barcodeTaken(UUID tenantId, String barcode, UUID exceptId) {
        if (exists("lower(barcode) = lower(:v)", tenantId, barcode, exceptId)) {
            return true;
        }
        Boolean item = jdbc.queryForObject(
                "select exists (select 1 from barcode where tenant_id = :tenantId and lower(code) = lower(:v))",
                new MapSqlParameterSource("tenantId", tenantId).addValue("v", barcode), Boolean.class);
        return Boolean.TRUE.equals(item);
    }

    private boolean exists(String condition, UUID tenantId, String value, UUID exceptId) {
        Boolean e = jdbc.queryForObject("select exists (select 1 from item_bundle where tenant_id = :tenantId and "
                + condition + " and id <> :id)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("v", value)
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class);
        return Boolean.TRUE.equals(e);
    }

    public UUID insert(UUID tenantId, Values v, UUID idempotencyKey, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into item_bundle (id, tenant_id, code, name, barcode, is_active, idempotency_key, created_at,
                                         created_by, updated_at, updated_by)
                values (:id, :tenantId, :code, :name, :barcode, :active, :key, :now, :userId, :now, :userId)""",
                params(tenantId, id, v, userId, now).addValue("key", idempotencyKey));
        return id;
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update item_bundle set code = :code, name = :name, barcode = :barcode, is_active = :active,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    /** Replaces the whole component list, in the order given. */
    public void replaceLines(UUID tenantId, UUID bundleId, List<Component> lines, UUID userId, Instant now) {
        jdbc.update("delete from item_bundle_line where tenant_id = :tenantId and bundle_id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", bundleId));
        MapSqlParameterSource[] batch = new MapSqlParameterSource[lines.size()];
        for (int i = 0; i < batch.length; i++) {
            batch[i] = new MapSqlParameterSource("tenantId", tenantId).addValue("bundleId", bundleId)
                    .addValue("itemId", lines.get(i).itemId()).addValue("lineNo", i + 1)
                    .addValue("qty", lines.get(i).qty()).addValue("now", Timestamp.from(now))
                    .addValue("userId", userId);
        }
        jdbc.batchUpdate("""
                insert into item_bundle_line (bundle_id, item_id, tenant_id, line_no, qty, created_at, created_by,
                                              updated_at, updated_by)
                values (:bundleId, :itemId, :tenantId, :lineNo, :qty, :now, :userId, :now, :userId)""", batch);
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("code", v.code())
                .addValue("name", v.name()).addValue("barcode", v.barcode()).addValue("active", v.active())
                .addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}

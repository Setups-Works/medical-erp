package com.setupsworks.marunthagam.modules.catalog.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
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
 * Salts and compositions (CAT-15). Plain JDBC under the caller's RLS tenant, filtering on {@code tenant_id} as well.
 * A composition's lines are written once with it; its identity is the unique {@code composition_key}.
 */
@Repository
public class SaltStore {

    public record SaltRow(UUID id, String name, boolean active, Instant updatedAt, long version) {
    }

    public record LineRow(UUID saltId, String saltName, BigDecimal strength, String unitCode, String unitLabel) {
    }

    public record CompositionRow(UUID id, boolean active, Instant updatedAt, long version, List<LineRow> lines) {
    }

    /** One page of rows and how many there are in all. */
    public record Page<T>(List<T> rows, long total) {
    }

    private static final String SALT_SELECT = "select id, name, is_active, updated_at, version from salt "
            + "where tenant_id = :tenantId";

    private static final RowMapper<SaltRow> SALT = (rs, n) -> new SaltRow(rs.getObject("id", UUID.class),
            rs.getString("name"), rs.getBoolean("is_active"), rs.getTimestamp("updated_at").toInstant(),
            rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    SaltStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------------------------------------------------------------- salts

    /** Names containing {@code q} (case-insensitive), names starting with it first, then by name. */
    public Page<SaltRow> salts(UUID tenantId, String q, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("active", active)
                .addValue("q", q == null ? null : like(q)).addValue("starts", q == null ? null : like(q, true))
                .addValue("offset", offset).addValue("limit", limit);
        String where = (q == null ? "" : " and lower(name) like :q escape '\\'")
                + (active == null ? "" : " and is_active = :active");
        Long total = jdbc.queryForObject("select count(*) from salt where tenant_id = :tenantId" + where, p,
                Long.class);
        String order = q == null ? " order by lower(name), id"
                : " order by (lower(name) like :starts escape '\\') desc, lower(name), id";
        List<SaltRow> rows = jdbc.query(SALT_SELECT + where + order + " offset :offset limit :limit", p, SALT);
        return new Page<>(rows, total == null ? 0 : total);
    }

    public Optional<SaltRow> salt(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SALT_SELECT + " and id = :id" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), SALT).stream().findFirst();
    }

    public boolean saltNameTaken(UUID tenantId, String name, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from salt where tenant_id = :tenantId
                                  and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = lower(:name)
                                  and id <> :id)""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("name", name).addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /** The salt with this name, ignoring case and spacing, active or not. */
    public Optional<SaltRow> saltByName(UUID tenantId, String name) {
        return jdbc.query(SALT_SELECT + " and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = lower(:name)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("name", name), SALT).stream().findFirst();
    }

    /** Adds the salt; empty when the name is already there (also when another save adds it at once). */
    public Optional<UUID> insertSaltIfNew(UUID tenantId, String name, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        int rows = jdbc.update("""
                insert into salt (id, tenant_id, name, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :now, :userId, :now, :userId)
                on conflict do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("name", name)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return rows == 1 ? Optional.of(id) : Optional.empty();
    }

    public UUID insertSalt(UUID tenantId, String name, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into salt (id, tenant_id, name, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("name", name)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    public void updateSalt(UUID tenantId, UUID id, String name, boolean active, UUID userId, Instant now) {
        jdbc.update("""
                update salt set name = :name, is_active = :active, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("name", name)
                        .addValue("active", active).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public boolean saltInActiveComposition(UUID tenantId, UUID saltId) {
        Boolean used = jdbc.queryForObject("""
                select exists (select 1 from composition_line l join composition c on c.id = l.composition_id
                                where l.tenant_id = :tenantId and l.salt_id = :saltId and c.is_active)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("saltId", saltId), Boolean.class);
        return Boolean.TRUE.equals(used);
    }

    /** The salts among {@code ids} that exist for the tenant, id to row (a missing id is another tenant's or unknown). */
    public Map<UUID, SaltRow> saltsByIds(UUID tenantId, List<UUID> ids) {
        Map<UUID, SaltRow> found = new LinkedHashMap<>();
        jdbc.query(SALT_SELECT + " and id in (:ids)", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("ids", ids), SALT).forEach(r -> found.put(r.id(), r));
        return found;
    }

    // ---------------------------------------------------------------- compositions

    /** Compositions with a salt whose name contains {@code q}, newest first; lines loaded for the page. */
    public Page<CompositionRow> compositions(UUID tenantId, String q, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("active", active)
                .addValue("q", q == null ? null : like(q)).addValue("offset", offset).addValue("limit", limit);
        String where = (q == null ? "" : " and exists (select 1 from composition_line l join salt s on s.id = l.salt_id"
                + " where l.composition_id = c.id and lower(s.name) like :q escape '\\')")
                + (active == null ? "" : " and c.is_active = :active");
        Long total = jdbc.queryForObject("select count(*) from composition c where c.tenant_id = :tenantId" + where,
                p, Long.class);
        List<UUID> ids = jdbc.query("select c.id from composition c where c.tenant_id = :tenantId" + where
                + " order by c.created_at desc, c.id desc offset :offset limit :limit", p,
                (rs, n) -> rs.getObject("id", UUID.class));
        return new Page<>(load(tenantId, ids), total == null ? 0 : total);
    }

    public Optional<CompositionRow> composition(UUID tenantId, UUID id, boolean forUpdate) {
        if (forUpdate) {
            jdbc.query("select id from composition where tenant_id = :tenantId and id = :id for update",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> 1);
        }
        return load(tenantId, List.of(id)).stream().findFirst();
    }

    public Optional<UUID> compositionIdByKey(UUID tenantId, String key) {
        return jdbc.query("select id from composition where tenant_id = :tenantId and composition_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("key", key),
                (rs, n) -> rs.getObject("id", UUID.class)).stream().findFirst();
    }

    public record NewLine(UUID saltId, BigDecimal strength, String unitCode) {
    }

    public UUID insertComposition(UUID tenantId, String key, List<NewLine> lines, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into composition (id, tenant_id, composition_key, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :key, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("key", key)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        insertLines(tenantId, id, lines);
        return id;
    }

    /** Adds the composition with its lines; empty when the same composition is already there. */
    public Optional<UUID> insertCompositionIfNew(UUID tenantId, String key, List<NewLine> lines, UUID userId,
            Instant now) {
        UUID id = Uuids.v7();
        int rows = jdbc.update("""
                insert into composition (id, tenant_id, composition_key, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :key, :now, :userId, :now, :userId)
                on conflict do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("key", key)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        if (rows == 0) {
            return Optional.empty();
        }
        insertLines(tenantId, id, lines);
        return Optional.of(id);
    }

    private void insertLines(UUID tenantId, UUID id, List<NewLine> lines) {
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into composition_line (composition_id, salt_id, tenant_id, strength, unit_code)
                    values (:id, :saltId, :tenantId, :strength, :unit)""",
                    new MapSqlParameterSource("id", id).addValue("saltId", l.saltId()).addValue("tenantId", tenantId)
                            .addValue("strength", l.strength()).addValue("unit", l.unitCode()));
        }
    }

    public void setCompositionActive(UUID tenantId, UUID id, boolean active, UUID userId, Instant now) {
        jdbc.update("""
                update composition set is_active = :active, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("active", active)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** Strength units in use order: code and label from the platform list. */
    public List<String[]> units() {
        return jdbc.query("select code, label from lookup_option where list_code = 'strength_unit' and active "
                + "order by sort_order", new MapSqlParameterSource(),
                (rs, n) -> new String[] { rs.getString("code"), rs.getString("label") });
    }

    private List<CompositionRow> load(UUID tenantId, List<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<LineRow>> lines = new LinkedHashMap<>();
        jdbc.query("""
                select l.composition_id, l.salt_id, s.name, l.strength, l.unit_code, o.label
                  from composition_line l join salt s on s.id = l.salt_id and s.tenant_id = l.tenant_id
                  join lookup_option o on o.list_code = l.unit_list and o.code = l.unit_code
                 where l.tenant_id = :tenantId and l.composition_id in (:ids)
                 order by lower(s.name), l.salt_id""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("ids", ids), rs -> {
                    lines.computeIfAbsent(rs.getObject("composition_id", UUID.class), k -> new ArrayList<>())
                            .add(new LineRow(rs.getObject("salt_id", UUID.class), rs.getString("name"),
                                    rs.getBigDecimal("strength"), rs.getString("unit_code"), rs.getString("label")));
                });
        Map<UUID, CompositionRow> byId = new LinkedHashMap<>();
        jdbc.query("select id, is_active, updated_at, version from composition where tenant_id = :tenantId "
                + "and id in (:ids)", new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ids),
                rs -> {
                    UUID id = rs.getObject("id", UUID.class);
                    byId.put(id, new CompositionRow(id, rs.getBoolean("is_active"),
                            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"),
                            lines.getOrDefault(id, List.of())));
                });
        return ids.stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
    }

    private static String like(String q) {
        return like(q, false);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}

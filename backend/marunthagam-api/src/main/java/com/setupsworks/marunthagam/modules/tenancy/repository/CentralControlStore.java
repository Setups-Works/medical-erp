package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Head-office control over plain JDBC (PLT-29): the entity and field catalogue, the override policy, pushes with their per-outlet log and outlet overrides. What a push holds is read from the source tables the
 * catalogue names ({@code central_entity_source}, reference data checked by a database constraint), so no module's code is needed to push a new kind of data.
 */
@Repository
public class CentralControlStore {

    public record Entity(String code, String label, String description) {
    }

    public record Field(String entity, String field, String label) {
    }

    public record Snapshot(long records, String digest) {
    }

    public record Outlet(UUID id, String name, String code, boolean headOffice, long activeDevices, long overrides) {
    }

    public record Push(UUID id, String entity, long records, String digest, String note, String by, Instant at) {
    }

    public record PushOutlet(UUID pushId, UUID branchId, String branchName, String status, Instant deliveredAt) {
    }

    public record Override(UUID id, UUID branchId, String branchName, String entity, String entityId, String entityLabel, String field, String value, String by, Instant at) {
    }

    public record Record(String id, String label) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    CentralControlStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant at(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    // ---------------------------------------------------------------- catalogue and policy

    public List<Entity> entities() {
        return jdbc.query("select code, label, description from central_entity order by sort_order, code", (rs, n) -> new Entity(rs.getString(1), rs.getString(2), rs.getString(3)));
    }

    public List<Field> fields() {
        return jdbc.query("select entity, field, label from central_field order by entity, sort_order, field", (rs, n) -> new Field(rs.getString(1), rs.getString(2), rs.getString(3)));
    }

    public boolean entityExists(String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from central_entity where code = :c)", new MapSqlParameterSource("c", code), Boolean.class));
    }

    public boolean fieldExists(String entity, String field) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from central_field where entity = :e and field = :f)", new MapSqlParameterSource("e", entity).addValue("f", field), Boolean.class));
    }

    public List<String> allowed(UUID tenantId) {
        return jdbc.queryForList("select entity || '.' || field from outlet_override_policy where tenant_id = :t and allowed", new MapSqlParameterSource("t", tenantId), String.class);
    }

    public boolean isAllowed(UUID tenantId, String entity, String field) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from outlet_override_policy where tenant_id = :t and entity = :e and field = :f and allowed)",
                new MapSqlParameterSource("t", tenantId).addValue("e", entity).addValue("f", field), Boolean.class));
    }

    /** True when the stored value changed. */
    public boolean setPolicy(UUID tenantId, String entity, String field, boolean allowed, UUID by, Instant now) {
        boolean before = isAllowed(tenantId, entity, field);
        jdbc.update("insert into outlet_override_policy (tenant_id, entity, field, allowed, updated_at, updated_by) values (:t, :e, :f, :a, :now, :by) on conflict (tenant_id, entity, field) do update set allowed = :a, updated_at = :now, updated_by = :by",
                new MapSqlParameterSource("t", tenantId).addValue("e", entity).addValue("f", field).addValue("a", allowed).addValue("now", Timestamp.from(now)).addValue("by", by));
        return before != allowed;
    }

    public int deleteOverridesOf(UUID tenantId, String entity, String field) {
        return jdbc.update("delete from outlet_override where tenant_id = :t and entity = :e and field = :f", new MapSqlParameterSource("t", tenantId).addValue("e", entity).addValue("f", field));
    }

    // ---------------------------------------------------------------- what central data holds

    private List<String[]> sources(String entity) {
        return jdbc.query("select table_name, id_expr, label_expr from central_entity_source where entity = :e order by table_name", new MapSqlParameterSource("e", entity), (rs, n) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3) });
    }

    /** The row count and a SHA-256 over every row's id and version, across the entity's source tables. Any create, change or delete moves it. */
    public Snapshot snapshot(UUID tenantId, String entity) {
        long total = 0;
        StringBuilder joined = new StringBuilder();
        for (String[] s : sources(entity)) {
            // table and expression names come from the catalogue, whose constraints allow only lower-case letters, underscores and a cast.
            var row = jdbc.queryForMap("select count(*) as n, encode(sha256(convert_to(coalesce(string_agg(" + s[1] + " || ':' || version::text, ',' order by " + s[1] + "), ''), 'UTF8')), 'hex') as d from " + s[0] + " where tenant_id = :t",
                    new MapSqlParameterSource("t", tenantId));
            total += ((Number) row.get("n")).longValue();
            joined.append(row.get("d")).append('|');
        }
        return new Snapshot(total, sha256(joined.toString()));
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public List<Record> records(UUID tenantId, String entity, String q, int limit) {
        List<Record> out = new ArrayList<>();
        for (String[] s : sources(entity)) {
            String filter = q == null ? "" : " and lower(" + s[2] + ") like :q";
            MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("lim", limit);
            if (q != null) {
                p.addValue("q", "%" + q.toLowerCase().replace("%", "").replace("_", "") + "%");
            }
            out.addAll(jdbc.query("select " + s[1] + " as id, " + s[2] + " as label from " + s[0] + " where tenant_id = :t" + filter + " order by 2 limit :lim", p, (rs, n) -> new Record(rs.getString("id"), rs.getString("label"))));
        }
        return out.stream().limit(limit).toList();
    }

    public Optional<Record> record(UUID tenantId, String entity, String id) {
        for (String[] s : sources(entity)) {
            var found = jdbc.query("select " + s[1] + " as id, " + s[2] + " as label from " + s[0] + " where tenant_id = :t and " + s[1] + " = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> new Record(rs.getString("id"), rs.getString("label")));
            if (!found.isEmpty()) {
                return Optional.of(found.get(0));
            }
        }
        return Optional.empty();
    }

    // ---------------------------------------------------------------- outlets and pushes

    public List<Outlet> outlets(UUID tenantId) {
        return jdbc.query("select b.id, b.name, b.code, b.is_head_office, (select count(*) from device d where d.tenant_id = b.tenant_id and d.branch_id = b.id and d.status = 'ACTIVE') as devices, "
                + "(select count(*) from outlet_override o where o.tenant_id = b.tenant_id and o.branch_id = b.id) as overrides from branch b where b.tenant_id = :t order by b.is_head_office desc, b.name",
                new MapSqlParameterSource("t", tenantId), (rs, n) -> new Outlet(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getLong(5), rs.getLong(6)));
    }

    public Optional<Push> findPush(UUID tenantId, UUID id) {
        return jdbc.query(PUSH_SQL + " where p.tenant_id = :t and p.id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> push(rs)).stream().findFirst();
    }

    public Optional<Push> latestPush(UUID tenantId, String entity) {
        return jdbc.query(PUSH_SQL + " where p.tenant_id = :t and p.entity = :e order by p.pushed_at desc limit 1", new MapSqlParameterSource("t", tenantId).addValue("e", entity), (rs, n) -> push(rs)).stream().findFirst();
    }

    private static final String PUSH_SQL = "select p.id, p.entity, p.record_count, p.digest, p.note, u.full_name, p.pushed_at from central_push p left join app_user u on u.id = p.pushed_by";

    private static Push push(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Push(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3), rs.getString(4), rs.getString(5), rs.getString(6), at(rs.getTimestamp(7)));
    }

    public long countPushes(UUID tenantId, String entity, UUID branchId) {
        return jdbc.queryForObject("select count(*) from central_push p where p.tenant_id = :t" + pushFilter(entity, branchId), pushParams(tenantId, entity, branchId), Long.class);
    }

    private static String pushFilter(String entity, UUID branchId) {
        return (entity == null ? "" : " and p.entity = :e") + (branchId == null ? "" : " and exists (select 1 from central_push_outlet o where o.push_id = p.id and o.branch_id = :b)");
    }

    private static MapSqlParameterSource pushParams(UUID tenantId, String entity, UUID branchId) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        if (entity != null) {
            p.addValue("e", entity);
        }
        if (branchId != null) {
            p.addValue("b", branchId);
        }
        return p;
    }

    public List<Push> pushes(UUID tenantId, String entity, UUID branchId, int limit, int offset) {
        return jdbc.query(PUSH_SQL + " where p.tenant_id = :t" + pushFilter(entity, branchId) + " order by p.pushed_at desc, p.id limit :lim offset :off", pushParams(tenantId, entity, branchId).addValue("lim", limit).addValue("off", offset), (rs, n) -> push(rs));
    }

    public List<PushOutlet> pushOutlets(UUID tenantId, List<UUID> pushIds) {
        if (pushIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("select o.push_id, o.branch_id, b.name, o.status, o.delivered_at from central_push_outlet o join branch b on b.id = o.branch_id where o.tenant_id = :t and o.push_id in (:ids) order by b.is_head_office desc, b.name",
                new MapSqlParameterSource("t", tenantId).addValue("ids", pushIds), (rs, n) -> new PushOutlet(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), at(rs.getTimestamp(5))));
    }

    public void insertPush(UUID tenantId, UUID id, String entity, Snapshot snap, String note, UUID by, Instant now, List<UUID> branches) {
        jdbc.update("insert into central_push (id, tenant_id, entity, record_count, digest, note, pushed_by, pushed_at) values (:id, :t, :e, :n, :d, :note, :by, :now)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("e", entity).addValue("n", snap.records()).addValue("d", snap.digest()).addValue("note", note).addValue("by", by).addValue("now", Timestamp.from(now)));
        for (UUID b : branches) {
            jdbc.update("insert into central_push_outlet (push_id, tenant_id, branch_id, status) values (:p, :t, :b, 'PENDING')", new MapSqlParameterSource("p", id).addValue("t", tenantId).addValue("b", b));
        }
    }

    /** An outlet has the push once every active computer at it has synced after the push (an outlet with none has it at once). */
    public int deliverReady(UUID tenantId, Instant now) {
        return jdbc.update("update central_push_outlet o set status = 'DELIVERED', delivered_at = :now from central_push p where p.id = o.push_id and o.tenant_id = :t and o.status = 'PENDING' "
                + "and not exists (select 1 from device d where d.tenant_id = o.tenant_id and d.branch_id = o.branch_id and d.status = 'ACTIVE' and (d.last_sync_at is null or d.last_sync_at < p.pushed_at))",
                new MapSqlParameterSource("t", tenantId).addValue("now", Timestamp.from(now)));
    }

    /** Outlets of the latest push of this entity that have not got it yet. */
    public long pendingOutlets(UUID tenantId, UUID pushId) {
        return jdbc.queryForObject("select count(*) from central_push_outlet where tenant_id = :t and push_id = :p and status = 'PENDING'", new MapSqlParameterSource("t", tenantId).addValue("p", pushId), Long.class);
    }

    public List<UUID> branchIds(UUID tenantId) {
        return jdbc.queryForList("select id from branch where tenant_id = :t", new MapSqlParameterSource("t", tenantId), UUID.class);
    }

    public List<UUID> outletIdsOfPush(UUID tenantId, UUID pushId) {
        return jdbc.queryForList("select branch_id from central_push_outlet where tenant_id = :t and push_id = :p", new MapSqlParameterSource("t", tenantId).addValue("p", pushId), UUID.class);
    }

    public boolean allDelivered(UUID tenantId, UUID pushId) {
        return pendingOutlets(tenantId, pushId) == 0;
    }

    // ---------------------------------------------------------------- overrides

    private static final String OVERRIDE_SQL = "select o.id, o.branch_id, b.name, o.entity, o.entity_id, o.field, o.value, u.full_name, o.set_at from outlet_override o join branch b on b.id = o.branch_id left join app_user u on u.id = o.set_by where o.tenant_id = :t";

    private static Override override(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Override(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), null, rs.getString(6), rs.getString(7), rs.getString(8), at(rs.getTimestamp(9)));
    }

    public List<Override> overrides(UUID tenantId, UUID branchId, String entity) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        String f = "";
        if (branchId != null) {
            f += " and o.branch_id = :b";
            p.addValue("b", branchId);
        }
        if (entity != null) {
            f += " and o.entity = :e";
            p.addValue("e", entity);
        }
        return jdbc.query(OVERRIDE_SQL + f + " order by b.name, o.entity, o.set_at desc limit 500", p, (rs, n) -> override(rs));
    }

    public Optional<Override> findOverride(UUID tenantId, UUID id) {
        return jdbc.query(OVERRIDE_SQL + " and o.id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> override(rs)).stream().findFirst();
    }

    public void upsertOverride(UUID tenantId, UUID id, UUID branchId, String entity, String entityId, String field, String value, UUID by, Instant now) {
        jdbc.update("insert into outlet_override (id, tenant_id, branch_id, entity, entity_id, field, value, set_by, set_at, created_at, created_by, updated_at, updated_by) values (:id, :t, :b, :e, :eid, :f, :v, :by, :now, :now, :by, :now, :by) "
                + "on conflict (tenant_id, branch_id, entity, entity_id, field) do update set value = :v, set_by = :by, set_at = :now, updated_at = :now, updated_by = :by, version = outlet_override.version + 1",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("b", branchId).addValue("e", entity).addValue("eid", entityId).addValue("f", field).addValue("v", value).addValue("by", by).addValue("now", Timestamp.from(now)));
    }

    public Optional<UUID> overrideIdFor(UUID tenantId, UUID branchId, String entity, String entityId, String field) {
        return jdbc.queryForList("select id from outlet_override where tenant_id = :t and branch_id = :b and entity = :e and entity_id = :eid and field = :f",
                new MapSqlParameterSource("t", tenantId).addValue("b", branchId).addValue("e", entity).addValue("eid", entityId).addValue("f", field), UUID.class).stream().findFirst();
    }

    public boolean deleteOverride(UUID tenantId, UUID id) {
        return jdbc.update("delete from outlet_override where tenant_id = :t and id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id)) == 1;
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from branch where tenant_id = :t and id = :b)", new MapSqlParameterSource("t", tenantId).addValue("b", branchId), Boolean.class));
    }
}

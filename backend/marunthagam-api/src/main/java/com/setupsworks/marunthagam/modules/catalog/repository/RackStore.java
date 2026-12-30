package com.setupsworks.marunthagam.modules.catalog.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Racks (CAT-07): shelf / bin locations of a branch. Plain JDBC under the caller's RLS tenant, filtering on
 * {@code tenant_id} as well. The {@code branch} table is read directly (name, existence), as inventory does.
 */
@Repository
public class RackStore {

    /** What a rack holds; the code is already upper-case and text tidied by the service. */
    public record Values(String code, String name, String note, boolean active) {
    }

    public record Row(UUID id, UUID branchId, String branchName, Values values, long itemCount, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    /** A medicine kept on a rack. */
    public record Kept(UUID itemId, String itemCode, String itemName, boolean active) {
    }

    public record KeptPage(List<Kept> rows, long total) {
    }

    /** Where one medicine is kept at one branch. */
    public record Place(UUID branchId, String branchName, UUID rackId, String code, String name) {
    }

    private static final String FROM = " from rack r join branch b on b.tenant_id = r.tenant_id and b.id = r.branch_id"
            + " where r.tenant_id = :tenantId";

    private static final String SELECT = "select r.id, r.branch_id, b.name as branch_name, r.code, r.name, "
            + "r.shelf_note, r.is_active, r.updated_at, r.version, (select count(*) from item_rack k join item i on i.id = k.item_id "
            + "and i.tenant_id = k.tenant_id and i.merged_into_id is null where k.tenant_id = r.tenant_id and k.rack_id = r.id) as item_count" + FROM;

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
            new Values(rs.getString("code"), rs.getString("name"), rs.getString("shelf_note"),
                    rs.getBoolean("is_active")),
            rs.getLong("item_count"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    RackStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        Integer n = jdbc.queryForObject("select count(*) from branch where tenant_id = :tenantId and id = :branchId",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId), Integer.class);
        return n != null && n > 0;
    }

    /** Codes or names containing {@code q} (case-insensitive), those starting with it first, then by branch and code. */
    public Page page(UUID tenantId, UUID branchId, String q, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("offset", offset)
                .addValue("limit", limit);
        String where = "";
        if (branchId != null) {
            where += " and r.branch_id = :branchId";
            p.addValue("branchId", branchId);
        }
        if (q != null) {
            where += " and (lower(r.code) like :q escape '\\' or lower(r.name) like :q escape '\\')";
            p.addValue("q", like(q, false)).addValue("starts", like(q, true));
        }
        if (active != null) {
            where += " and r.is_active = :active";
            p.addValue("active", active);
        }
        Long total = jdbc.queryForObject("select count(*)" + FROM + where, p, Long.class);
        String order = q == null ? " order by lower(b.name), r.code, r.id"
                : " order by (lower(r.code) like :starts escape '\\' or lower(r.name) like :starts escape '\\') desc,"
                        + " lower(b.name), r.code, r.id";
        return new Page(jdbc.query(SELECT + where + order + " offset :offset limit :limit", p, ROW),
                total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        // "for update of r": the lock goes on the rack only, not on the branch row joined for its name.
        return jdbc.query(SELECT + " and r.id = :id" + (forUpdate ? " for update of r" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    /** Codes are stored upper-case, so an equal upper-case code is the same code in any case. */
    public boolean codeTaken(UUID tenantId, UUID branchId, String code, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from rack where tenant_id = :tenantId and branch_id = :branchId
                                  and code = :code and id <> :id)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("code", code).addValue("id", exceptId == null ? new UUID(0, 0) : exceptId),
                Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    public UUID insert(UUID tenantId, UUID branchId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into rack (id, tenant_id, branch_id, code, name, shelf_note, is_active, created_at, created_by,
                                  updated_at, updated_by)
                values (:id, :tenantId, :branchId, :code, :name, :note, :active, :now, :userId, :now, :userId)""",
                params(tenantId, id, v, userId, now).addValue("branchId", branchId));
        return id;
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update rack set code = :code, name = :name, shelf_note = :note, is_active = :active,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    public KeptPage kept(UUID tenantId, UUID rackId, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("rackId", rackId)
                .addValue("offset", offset).addValue("limit", limit);
        String from = " from item_rack k join item i on i.id = k.item_id and i.tenant_id = k.tenant_id"
                + " where k.tenant_id = :tenantId and k.rack_id = :rackId and i.merged_into_id is null";
        Long total = jdbc.queryForObject("select count(*)" + from, p, Long.class);
        return new KeptPage(jdbc.query("select i.id, i.code, i.name, i.is_active" + from
                + " order by lower(i.name), i.id offset :offset limit :limit", p,
                (rs, n) -> new Kept(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4))),
                total == null ? 0 : total);
    }

    /** Which of these are medicines that can be kept somewhere: this business's own, active and not merged away. */
    public List<UUID> placeable(UUID tenantId, Collection<UUID> itemIds) {
        return jdbc.queryForList("select id from item where tenant_id = :tenantId and id in (:ids) and is_active and merged_into_id is null",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", itemIds), UUID.class);
    }

    /** Puts the medicines on the rack, taking them off any other rack of its branch. Gives how many rows changed. */
    public int place(UUID tenantId, UUID branchId, UUID rackId, Collection<UUID> itemIds, UUID userId, Instant now) {
        int changed = 0;
        for (UUID item : itemIds) {
            changed += jdbc.update("""
                    insert into item_rack (tenant_id, branch_id, item_id, rack_id, updated_at, updated_by)
                    values (:tenantId, :branchId, :item, :rackId, :now, :userId)
                    on conflict (tenant_id, branch_id, item_id) do update
                       set rack_id = excluded.rack_id, updated_at = excluded.updated_at, updated_by = excluded.updated_by
                     where item_rack.rack_id <> excluded.rack_id""",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId).addValue("item", item)
                            .addValue("rackId", rackId).addValue("now", Timestamp.from(now)).addValue("userId", userId));
        }
        return changed;
    }

    public int takeOff(UUID tenantId, UUID rackId, UUID itemId) {
        return jdbc.update("delete from item_rack where tenant_id = :tenantId and rack_id = :rackId and item_id = :itemId",
                new MapSqlParameterSource("tenantId", tenantId).addValue("rackId", rackId).addValue("itemId", itemId));
    }

    public List<Place> places(UUID tenantId, UUID itemId) {
        return jdbc.query("""
                select k.branch_id, b.name as branch_name, r.id, r.code, r.name
                  from item_rack k
                  join rack r on r.id = k.rack_id and r.tenant_id = k.tenant_id
                  join branch b on b.id = k.branch_id and b.tenant_id = k.tenant_id
                 where k.tenant_id = :tenantId and k.item_id = :itemId order by lower(b.name), b.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId),
                (rs, n) -> new Place(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                        rs.getString(4), rs.getString(5)));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("code", v.code())
                .addValue("name", v.name()).addValue("note", v.note()).addValue("active", v.active())
                .addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}

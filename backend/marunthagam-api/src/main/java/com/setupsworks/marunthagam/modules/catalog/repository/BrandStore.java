package com.setupsworks.marunthagam.modules.catalog.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Brands (CAT-16): a commercial name with its manufacturer and marketer (rows of the manufacturer table). Plain JDBC under
 * the caller's RLS tenant, filtering on {@code tenant_id} as well.
 */
@Repository
public class BrandStore {

    public record Values(String name, UUID manufacturerId, UUID marketerId, boolean active) {
    }

    /** {@code itemCount}: medicines whose brand text equals the brand's name (ignoring case and spacing). */
    public record Row(UUID id, Values values, String manufacturerName, String marketerName, long itemCount,
            Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    public record Maker(UUID id, String name, boolean active) {
    }

    private static final String SELECT = """
            select b.id, b.name, b.manufacturer_id, b.marketer_id, b.is_active, b.updated_at, b.version,
                   m.name as manufacturer_name, k.name as marketer_name,
                   (select count(*) from item i where i.tenant_id = b.tenant_id
                       and lower(regexp_replace(btrim(i.brand), '\\s+', ' ', 'g'))
                         = lower(regexp_replace(btrim(b.name), '\\s+', ' ', 'g'))) as item_count
              from brand b
              left join manufacturer m on m.id = b.manufacturer_id and m.tenant_id = b.tenant_id
              left join manufacturer k on k.id = b.marketer_id and k.tenant_id = b.tenant_id
             where b.tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            new Values(rs.getString("name"), rs.getObject("manufacturer_id", UUID.class),
                    rs.getObject("marketer_id", UUID.class), rs.getBoolean("is_active")),
            rs.getString("manufacturer_name"), rs.getString("marketer_name"), rs.getLong("item_count"),
            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    BrandStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Names containing {@code q}, names starting with it first. {@code makerId} matches the manufacturer or marketer. */
    public Page page(UUID tenantId, String q, UUID makerId, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("makerId", makerId)
                .addValue("active", active).addValue("q", q == null ? null : like(q, false))
                .addValue("starts", q == null ? null : like(q, true)).addValue("offset", offset)
                .addValue("limit", limit);
        String where = (q == null ? "" : " and lower(b.name) like :q escape '\\'")
                + (makerId == null ? "" : " and (b.manufacturer_id = :makerId or b.marketer_id = :makerId)")
                + (active == null ? "" : " and b.is_active = :active");
        Long total = jdbc.queryForObject("select count(*) from brand b where b.tenant_id = :tenantId" + where, p,
                Long.class);
        String order = q == null ? " order by lower(b.name), b.id"
                : " order by (lower(b.name) like :starts escape '\\') desc, lower(b.name), b.id";
        List<Row> rows = jdbc.query(SELECT + where + order + " offset :offset limit :limit", p, ROW);
        return new Page(rows, total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        // "for update of b": lock only the brand row, not the joined manufacturers.
        return jdbc.query(SELECT + " and b.id = :id" + (forUpdate ? " for update of b" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    public boolean nameTaken(UUID tenantId, String name, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from brand where tenant_id = :tenantId
                                  and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = lower(:name)
                                  and id <> :id)""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("name", name).addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /** The manufacturer of this tenant with this id, or empty (unknown or another tenant's). */
    public Optional<Maker> maker(UUID tenantId, UUID id) {
        return jdbc.query("select id, name, is_active from manufacturer where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> new Maker(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("is_active")))
                .stream().findFirst();
    }

    public List<Maker> activeMakers(UUID tenantId) {
        return jdbc.query("select id, name, is_active from manufacturer where tenant_id = :tenantId and is_active "
                + "order by lower(name), id", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new Maker(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("is_active")));
    }

    /** Adds the brand; empty when the name is already there (also when another save adds it at once). */
    public Optional<UUID> insertIfNew(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        int rows = jdbc.update("""
                insert into brand (id, tenant_id, name, manufacturer_id, marketer_id, is_active, created_at, created_by,
                                   updated_at, updated_by)
                values (:id, :tenantId, :name, :manufacturerId, :marketerId, :active, :now, :userId, :now, :userId)
                on conflict do nothing""", params(tenantId, id, v, userId, now));
        return rows == 1 ? Optional.of(id) : Optional.empty();
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into brand (id, tenant_id, name, manufacturer_id, marketer_id, is_active, created_at, created_by,
                                   updated_at, updated_by)
                values (:id, :tenantId, :name, :manufacturerId, :marketerId, :active, :now, :userId, :now, :userId)""",
                params(tenantId, id, v, userId, now));
        return id;
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update brand set name = :name, manufacturer_id = :manufacturerId, marketer_id = :marketerId,
                       is_active = :active, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("name", v.name())
                .addValue("manufacturerId", v.manufacturerId()).addValue("marketerId", v.marketerId())
                .addValue("active", v.active()).addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}

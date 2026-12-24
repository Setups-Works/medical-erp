package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind.Field;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The document masters (DOC-04): plain JDBC under the caller's RLS tenant, filtering on {@code tenant_id} as well. The
 * table and column names come from {@link MasterKind} (constants), never from a request; every value is a bound
 * parameter. A column a kind doesn't have reads as null and is never written.
 */
@Repository
public class DocumentMasterStore {

    /** What a master holds; text is already tidied by the service. Fields a kind doesn't carry stay null. */
    public record Values(String code, String name, String mobile, String email, BigDecimal commissionPercent,
            String gstin, String body, boolean active, String pan) {
    }

    public record Row(UUID id, Values values, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    DocumentMasterStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static String col(MasterKind k, Field f, String column) {
        return k.has(f) ? column : "null as " + column;
    }

    private static String select(MasterKind k) {
        return "select id, " + col(k, Field.CODE, "code") + ", " + k.nameColumn() + " as name, "
                + col(k, Field.MOBILE, "mobile") + ", " + col(k, Field.EMAIL, "email") + ", "
                + col(k, Field.COMMISSION, "commission_percent") + ", " + col(k, Field.GSTIN, "gstin") + ", "
                + col(k, Field.BODY, "body") + ", " + col(k, Field.PAN, "pan") + ", is_active, updated_at, version from " + k.table()
                + " where tenant_id = :tenantId";
    }

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            new Values(rs.getString("code"), rs.getString("name"), rs.getString("mobile"), rs.getString("email"),
                    rs.getBigDecimal("commission_percent"), rs.getString("gstin"), rs.getString("body"),
                    rs.getBoolean("is_active"), rs.getString("pan")),
            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    /** Names (and codes, for kinds that have one) containing {@code q}, those starting with it first, then by name. */
    public Page page(MasterKind k, UUID tenantId, String q, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("active", active)
                .addValue("q", q == null ? null : like(q, false)).addValue("starts", q == null ? null : like(q, true))
                .addValue("offset", offset).addValue("limit", limit);
        String match = "lower(" + k.nameColumn() + ") like %s escape '\\'"
                + (k.has(Field.CODE) ? " or lower(code) like %s escape '\\'" : "");
        String where = (q == null ? "" : " and (" + match.replace("%s", ":q") + ")")
                + (active == null ? "" : " and is_active = :active");
        Long total = jdbc.queryForObject("select count(*) from " + k.table() + " where tenant_id = :tenantId" + where,
                p, Long.class);
        String order = q == null ? " order by lower(" + k.nameColumn() + "), id"
                : " order by (" + match.replace("%s", ":starts") + ") desc, lower(" + k.nameColumn() + "), id";
        return new Page(jdbc.query(select(k) + where + order + " offset :offset limit :limit", p, ROW),
                total == null ? 0 : total);
    }

    public Optional<Row> find(MasterKind k, UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(select(k) + " and id = :id" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    /** Codes are stored upper-case, so an equal upper-case code is the same code in any case. */
    public boolean codeTaken(MasterKind k, UUID tenantId, String code, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("select exists (select 1 from " + k.table()
                + " where tenant_id = :tenantId and code = :code and id <> :id)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", code)
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /** The same normalisation as the unique index: case and runs of spaces ignored. */
    public boolean nameTaken(MasterKind k, UUID tenantId, String name, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("select exists (select 1 from " + k.table() + " where tenant_id = :tenantId"
                + " and lower(regexp_replace(btrim(" + k.nameColumn() + "), '\\s+', ' ', 'g')) = lower(:name)"
                + " and id <> :id)", new MapSqlParameterSource("tenantId", tenantId).addValue("name", name)
                .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    public UUID insert(MasterKind k, UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        List<String> columns = new ArrayList<>(List.of("id", "tenant_id", k.nameColumn(), "is_active", "created_at",
                "created_by", "updated_at", "updated_by"));
        List<String> params = new ArrayList<>(List.of(":id", ":tenantId", ":name", ":active", ":now", ":userId", ":now",
                ":userId"));
        for (Field f : k.fieldList()) {
            columns.add(column(f));
            params.add(":" + param(f));
        }
        jdbc.update("insert into " + k.table() + " (" + String.join(", ", columns) + ") values ("
                + String.join(", ", params) + ")", params(tenantId, id, v, userId, now));
        return id;
    }

    public void update(MasterKind k, UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        List<String> sets = new ArrayList<>(List.of(k.nameColumn() + " = :name", "is_active = :active",
                "updated_at = :now", "updated_by = :userId", "version = version + 1"));
        for (Field f : k.fieldList()) {
            sets.add(column(f) + " = :" + param(f));
        }
        jdbc.update("update " + k.table() + " set " + String.join(", ", sets)
                + " where tenant_id = :tenantId and id = :id", params(tenantId, id, v, userId, now));
    }

    private static String column(Field f) {
        return switch (f) {
            case CODE -> "code";
            case MOBILE -> "mobile";
            case EMAIL -> "email";
            case COMMISSION -> "commission_percent";
            case GSTIN -> "gstin";
            case BODY -> "body";
            case PAN -> "pan";
        };
    }

    private static String param(Field f) {
        return switch (f) {
            case COMMISSION -> "commission";
            default -> f.name().toLowerCase();
        };
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("name", v.name())
                .addValue("active", v.active()).addValue("code", v.code()).addValue("mobile", v.mobile())
                .addValue("email", v.email()).addValue("commission", v.commissionPercent())
                .addValue("gstin", v.gstin()).addValue("body", v.body()).addValue("pan", v.pan()).addValue("now", Timestamp.from(now))
                .addValue("userId", userId);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}

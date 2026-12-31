package com.setupsworks.marunthagam.modules.audit.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Plain JDBC on {@code audit_log}: insert-only (a trigger refuses update and delete) and partitioned by month, which
 * JPA adds nothing to. Reads run under the caller's RLS tenant and also filter on {@code tenant_id} so the tenant
 * indexes are used. Filters are bound parameters; only fixed clause text is joined.
 */
@Repository
public class AuditLogStore {

    /** One stored entry; {@code before} / {@code after} are JSON text. */
    public record Row(UUID id, UUID tenantId, UUID userId, String action, String entityType, String entityId,
            String summary, String before, String after, String ip, Instant at, UUID branchId) {
    }

    /** {@code entityTypes}, when not null, keeps only entries about one of those kinds of record. */
    public record Filter(UUID tenantId, UUID userId, String action, String entityType, String entityId,
            Instant from, Instant to, List<String> entityTypes, UUID branchId) {

        public Filter(UUID tenantId, UUID userId, String action, String entityType, String entityId, Instant from,
                Instant to, List<String> entityTypes) {
            this(tenantId, userId, action, entityType, entityId, from, to, entityTypes, null);
        }

        public Filter(UUID tenantId, UUID userId, String action, String entityType, String entityId, Instant from,
                Instant to) {
            this(tenantId, userId, action, entityType, entityId, from, to, null, null);
        }
    }

    private final NamedParameterJdbcTemplate jdbc;

    AuditLogStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Row r) {
        jdbc.update("""
                insert into audit_log (id, tenant_id, user_id, action, entity_type, entity_id, summary, before, after,
                                       ip, at, branch_id)
                values (:id, :tenantId, :userId, :action, :entityType, :entityId, :summary, cast(:before as jsonb),
                        cast(:after as jsonb), :ip, :at, :branchId)""", new MapSqlParameterSource()
                .addValue("id", r.id()).addValue("tenantId", r.tenantId()).addValue("userId", r.userId())
                .addValue("action", r.action()).addValue("entityType", r.entityType())
                .addValue("entityId", r.entityId()).addValue("summary", r.summary())
                .addValue("before", r.before()).addValue("after", r.after()).addValue("ip", r.ip())
                .addValue("at", Timestamp.from(r.at())).addValue("branchId", r.branchId(), java.sql.Types.OTHER));
    }

    /** One round trip for many entries (a bulk change writes one per medicine). */
    public void insertAll(List<Row> rows) {
        jdbc.batchUpdate("""
                insert into audit_log (id, tenant_id, user_id, action, entity_type, entity_id, summary, before, after,
                                       ip, at, branch_id)
                values (:id, :tenantId, :userId, :action, :entityType, :entityId, :summary, cast(:before as jsonb),
                        cast(:after as jsonb), :ip, :at, :branchId)""", rows.stream().map(r -> new MapSqlParameterSource()
                .addValue("id", r.id()).addValue("tenantId", r.tenantId()).addValue("userId", r.userId())
                .addValue("action", r.action()).addValue("entityType", r.entityType())
                .addValue("entityId", r.entityId()).addValue("summary", r.summary())
                .addValue("before", r.before()).addValue("after", r.after()).addValue("ip", r.ip())
                .addValue("at", Timestamp.from(r.at())).addValue("branchId", r.branchId(), java.sql.Types.OTHER)).toArray(MapSqlParameterSource[]::new));
    }

    public long count(Filter f) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        Long n = jdbc.queryForObject("select count(*) from audit_log where " + where(f, params), params, Long.class);
        return n == null ? 0 : n;
    }

    /** Newest first; ties (same instant) by id, which is time-ordered too. */
    public List<Row> page(Filter f, int offset, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = "select id, tenant_id, user_id, action, entity_type, entity_id, summary, before::text as b, "
                + "after::text as a, ip, at, branch_id from audit_log where " + where(f, params)
                + " order by at desc, id desc offset :offset limit :limit";
        params.addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(sql, params, (rs, i) -> new Row(rs.getObject("id", UUID.class),
                rs.getObject("tenant_id", UUID.class), rs.getObject("user_id", UUID.class), rs.getString("action"),
                rs.getString("entity_type"), rs.getString("entity_id"), rs.getString("summary"), rs.getString("b"),
                rs.getString("a"), rs.getString("ip"), rs.getTimestamp("at").toInstant(),
                rs.getObject("branch_id", UUID.class)));
    }

    /** As {@link #count} but leaving out the given kinds of record (the "Other" area of the Activity timeline). */
    public long countExcluding(Filter f, List<String> excluded) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String where = where(f, params) + " and entity_type not in (:excluded)";
        params.addValue("excluded", excluded);
        Long n = jdbc.queryForObject("select count(*) from audit_log where " + where, params, Long.class);
        return n == null ? 0 : n;
    }

    /** As {@link #page} but leaving out the given kinds of record. */
    public List<Row> pageExcluding(Filter f, List<String> excluded, int offset, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = "select id, tenant_id, user_id, action, entity_type, entity_id, summary, before::text as b, "
                + "after::text as a, ip, at, branch_id from audit_log where " + where(f, params)
                + " and entity_type not in (:excluded) order by at desc, id desc offset :offset limit :limit";
        params.addValue("excluded", excluded).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(sql, params, (rs, i) -> new Row(rs.getObject("id", UUID.class),
                rs.getObject("tenant_id", UUID.class), rs.getObject("user_id", UUID.class), rs.getString("action"),
                rs.getString("entity_type"), rs.getString("entity_id"), rs.getString("summary"), rs.getString("b"),
                rs.getString("a"), rs.getString("ip"), rs.getTimestamp("at").toInstant(),
                rs.getObject("branch_id", UUID.class)));
    }

    /** A month {@link #ensureMonths} created, or could not create because the default partition holds its rows. */
    public record MonthPartition(LocalDate month, boolean created, boolean blocked) {
    }

    /**
     * Creates the missing monthly partitions from this month to {@code ahead} months on, through the owner-run
     * {@code audit_log_ensure_months} (the app's role has no DDL rights). Months that already exist are not listed.
     */
    public List<MonthPartition> ensureMonths(int ahead) {
        return jdbc.query("select month, created, blocked from audit_log_ensure_months(:ahead)",
                new MapSqlParameterSource("ahead", ahead),
                (rs, i) -> new MonthPartition(rs.getObject("month", LocalDate.class), rs.getBoolean("created"),
                        rs.getBoolean("blocked")));
    }

    /** The filter as SQL conditions on bound parameters; shared with the export, which reads the same entries. */
    static String whereClause(Filter f, MapSqlParameterSource params) {
        return where(f, params);
    }

    private static String where(Filter f, MapSqlParameterSource params) {
        List<String> clauses = new ArrayList<>();
        clauses.add("tenant_id = :tenantId");
        params.addValue("tenantId", f.tenantId());
        if (f.userId() != null) {
            clauses.add("user_id = :userId");
            params.addValue("userId", f.userId());
        }
        if (f.action() != null) {
            clauses.add("action = :action");
            params.addValue("action", f.action());
        }
        if (f.entityType() != null) {
            clauses.add("entity_type = :entityType");
            params.addValue("entityType", f.entityType());
        }
        if (f.entityTypes() != null) {
            clauses.add("entity_type in (:entityTypes)");
            params.addValue("entityTypes", f.entityTypes());
        }
        if (f.entityId() != null) {
            clauses.add("entity_id = :entityId");
            params.addValue("entityId", f.entityId());
        }
        if (f.branchId() != null) {
            clauses.add("branch_id = :branchId");
            params.addValue("branchId", f.branchId());
        }
        if (f.from() != null) {
            clauses.add("at >= :from");
            params.addValue("from", Timestamp.from(f.from()));
        }
        if (f.to() != null) {
            clauses.add("at < :to");
            params.addValue("to", Timestamp.from(f.to()));
        }
        return String.join(" and ", clauses);
    }
}

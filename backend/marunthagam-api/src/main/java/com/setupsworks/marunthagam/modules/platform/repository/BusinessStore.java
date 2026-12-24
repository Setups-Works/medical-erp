package com.setupsworks.marunthagam.modules.platform.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Businesses as Marunthagam staff see them (PLT-15). Reads the {@code tenant} row (policy platform_read) and the numbers from
 * {@code platform_customer_usage()}; no other tenant table is opened to staff.
 */
@Repository
public class BusinessStore {

    public record CustomerRow(UUID id, String name, String code, String status, Instant createdAt, long users,
            long branches, long stepsDone, String channel, Instant suspendedAt, String suspensionReason) {
    }

    public record Totals(long businesses, long active, long suspended, long joinedRecently, long users, long branches) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    BusinessStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String FROM = """
            from tenant t
            join platform_customer_usage() u on u.tenant_id = t.id
            left join tenant_release_channel c on c.tenant_id = t.id
            where (:status = '' or t.status = :status)
              and (:q = '' or lower(t.name) like :like or lower(t.code) like :like)""";

    private static MapSqlParameterSource filter(String q, String status) {
        return new MapSqlParameterSource("q", q).addValue("status", status)
                .addValue("like", "%" + q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
    }

    public long count(String q, String status) {
        Long n = jdbc.queryForObject("select count(*) " + FROM, filter(q, status), Long.class);
        return n == null ? 0 : n;
    }

    public List<CustomerRow> page(String q, String status, int offset, int size) {
        return jdbc.query("""
                select t.id, t.name, t.code, t.status, t.created_at, u.users, u.branches, u.steps_done,
                       coalesce(c.channel, 'STABLE') as channel, t.suspended_at, t.suspension_reason
                """ + FROM + """

                order by t.created_at desc, t.id desc offset :offset limit :size""",
                filter(q, status).addValue("offset", offset).addValue("size", size),
                BusinessStore::customer);
    }

    public java.util.Optional<CustomerRow> find(UUID id) {
        return jdbc.query("""
                select t.id, t.name, t.code, t.status, t.created_at, u.users, u.branches, u.steps_done,
                       coalesce(c.channel, 'STABLE') as channel, t.suspended_at, t.suspension_reason
                """ + FROM + " and t.id = :id", filter("", "").addValue("id", id), BusinessStore::customer)
                .stream().findFirst();
    }

    /** True when the business changed status (ACTIVE to SUSPENDED or back); the database function checks the realm. */
    public boolean setStatus(UUID id, String status, String reason, UUID by) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select platform_set_tenant_status(:id, :status, :reason, :by)",
                new MapSqlParameterSource("id", id).addValue("status", status).addValue("reason", reason)
                        .addValue("by", by, java.sql.Types.OTHER), Boolean.class));
    }

    private static CustomerRow customer(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        java.sql.Timestamp suspended = rs.getTimestamp("suspended_at");
        return new CustomerRow(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("code"),
                rs.getString("status"), rs.getTimestamp("created_at").toInstant(), rs.getLong("users"),
                rs.getLong("branches"), rs.getLong("steps_done"), rs.getString("channel"),
                suspended == null ? null : suspended.toInstant(), rs.getString("suspension_reason"));
    }

    public long requiredSteps() {
        Long n = jdbc.queryForObject("select count(*) from onboarding_step where required and available",
                new MapSqlParameterSource(), Long.class);
        return n == null ? 0 : n;
    }

    public Totals totals(Instant since) {
        return jdbc.queryForObject("""
                select count(*) as businesses,
                       count(*) filter (where t.status = 'ACTIVE') as active,
                       count(*) filter (where t.status = 'SUSPENDED') as suspended,
                       count(*) filter (where t.created_at >= :since) as recent,
                       coalesce(sum(u.users), 0) as users, coalesce(sum(u.branches), 0) as branches
                  from tenant t join platform_customer_usage() u on u.tenant_id = t.id""",
                new MapSqlParameterSource("since", java.sql.Timestamp.from(since)),
                (rs, i) -> new Totals(rs.getLong("businesses"), rs.getLong("active"), rs.getLong("suspended"),
                        rs.getLong("recent"), rs.getLong("users"), rs.getLong("branches")));
    }

    /** Setup complete = every required, available step done. */
    public long setupComplete(long required) {
        Long n = jdbc.queryForObject(
                "select count(*) from platform_customer_usage() where steps_done >= :r",
                new MapSqlParameterSource("r", required), Long.class);
        return n == null ? 0 : n;
    }
}

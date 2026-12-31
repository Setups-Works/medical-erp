package com.setupsworks.marunthagam.modules.subscription.repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@code tenant_subscription} rows (one per business). Staff read and write any row; a business reads only its own
 * (row level security). Sizes come from the numbers-only function {@code platform_customer_usage()}.
 */
@Repository
public class SubscriptionStore {

    private static final String SELECT = "select id, tenant_id, plan_id, plan_code, plan_name, edition, max_users, "
            + "max_branches, max_devices, max_invoices_per_month, array_to_string(features, ',') as features, "
            + "grace_days, is_trial, starts_on, ends_on, version from tenant_subscription";

    public record Row(UUID id, UUID tenantId, UUID planId, String planCode, String planName, String edition,
            Integer maxUsers, Integer maxBranches, Integer maxDevices, Integer maxInvoicesPerMonth,
            List<String> features, int graceDays, boolean trial, LocalDate startsOn, LocalDate endsOn, long version) {
    }

    public record Usage(long users, long branches) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    SubscriptionStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Row> find(UUID tenantId) {
        return jdbc.query(SELECT + " where tenant_id = :t", new MapSqlParameterSource("t", tenantId),
                SubscriptionStore::row).stream().findFirst();
    }

    /** Name of the business, or empty when it doesn't exist (staff may read the tenant row, nothing else of it). */
    public Optional<String> tenantName(UUID tenantId) {
        return jdbc.queryForList("select name from tenant where id = :t", new MapSqlParameterSource("t", tenantId),
                String.class).stream().findFirst();
    }

    public Usage usage(UUID tenantId) {
        return jdbc.query("select users, branches from platform_customer_usage() where tenant_id = :t",
                new MapSqlParameterSource("t", tenantId), (rs, i) -> new Usage(rs.getLong(1), rs.getLong(2))).stream()
                .findFirst().orElse(new Usage(0, 0));
    }

    public void insert(Row r, UUID by, Instant now) {
        jdbc.update("""
                insert into tenant_subscription (id, tenant_id, plan_id, plan_code, plan_name, edition, max_users,
                    max_branches, max_devices, max_invoices_per_month, features, grace_days, is_trial, starts_on,
                    ends_on, created_at, created_by, updated_at, updated_by)
                values (:id, :tenant, :plan, :code, :name, :edition, :users, :branches, :devices, :invoices,
                    string_to_array(:features, ','), :grace, :trial, :starts, :ends, :now, :by, :now, :by)""",
                params(r, by, now));
    }

    /** False when the version moved on. */
    public boolean update(Row r, UUID by, Instant now) {
        return jdbc.update("""
                update tenant_subscription set plan_id = :plan, plan_code = :code, plan_name = :name,
                    edition = :edition, max_users = :users, max_branches = :branches, max_devices = :devices,
                    max_invoices_per_month = :invoices, features = string_to_array(:features, ','),
                    grace_days = :grace, is_trial = :trial, starts_on = :starts, ends_on = :ends,
                    updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenant and version = :version""",
                params(r, by, now).addValue("version", r.version())) == 1;
    }

    private static MapSqlParameterSource params(Row r, UUID by, Instant now) {
        return new MapSqlParameterSource("id", r.id()).addValue("tenant", r.tenantId()).addValue("plan", r.planId())
                .addValue("code", r.planCode()).addValue("name", r.planName()).addValue("edition", r.edition())
                .addValue("users", r.maxUsers(), Types.INTEGER).addValue("branches", r.maxBranches(), Types.INTEGER)
                .addValue("devices", r.maxDevices(), Types.INTEGER)
                .addValue("invoices", r.maxInvoicesPerMonth(), Types.INTEGER)
                .addValue("features", String.join(",", r.features())).addValue("grace", r.graceDays())
                .addValue("trial", r.trial()).addValue("starts", Date.valueOf(r.startsOn()))
                .addValue("ends", Date.valueOf(r.endsOn())).addValue("by", by, Types.OTHER)
                .addValue("now", Timestamp.from(now));
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        String features = rs.getString("features");
        return new Row(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("plan_id", UUID.class), rs.getString("plan_code"), rs.getString("plan_name"),
                rs.getString("edition"), rs.getObject("max_users", Integer.class),
                rs.getObject("max_branches", Integer.class), rs.getObject("max_devices", Integer.class),
                rs.getObject("max_invoices_per_month", Integer.class),
                features == null || features.isEmpty() ? List.of() : List.of(features.split(",")),
                rs.getInt("grace_days"), rs.getBoolean("is_trial"), rs.getDate("starts_on").toLocalDate(),
                rs.getDate("ends_on").toLocalDate(), rs.getLong("version"));
    }
}

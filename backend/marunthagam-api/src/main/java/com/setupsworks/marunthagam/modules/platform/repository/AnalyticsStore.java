package com.setupsworks.marunthagam.modules.platform.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Platform-wide figures for the super-admin dashboard (DSH-09). Reads only what the platform realm may read: plans and
 * subscriptions (policy platform_all), the staff-owned security tables, and the numbers-only function platform_usage().
 */
@Repository
public class AnalyticsStore {

    /** One row per business: its plan (if any) and what it used. */
    public record Tenant(UUID id, String name, String code, String status, java.time.Instant createdAt, String planCode,
            String planName, boolean trial, LocalDate endsOn, BigDecimal listPrice, int durationMonths, String currency,
            Integer maxInvoices, Integer maxDevices, Integer maxUsers, Integer maxBranches, long invoicesToday,
            long invoicesMonth, long devices, long users, long branches, long stepsDone) {
    }

    public record Health(long openAlerts, long openIncidents, long openFindings) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    AnalyticsStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Tenant> tenants() {
        return jdbc.query("""
                select t.id, t.name, t.code, t.status, t.created_at,
                       s.plan_code, s.plan_name, coalesce(s.is_trial, false) as is_trial, s.ends_on,
                       p.list_price, p.duration_months, p.currency,
                       s.max_invoices_per_month, s.max_devices, s.max_users, s.max_branches,
                       us.invoices_today, us.invoices_month, us.devices, c.users, c.branches, c.steps_done
                  from tenant t
                  join platform_usage() us on us.tenant_id = t.id
                  join platform_customer_usage() c on c.tenant_id = t.id
                  left join tenant_subscription s on s.tenant_id = t.id
                  left join plan p on p.id = s.plan_id
                 order by t.created_at, t.id""", new MapSqlParameterSource(), (rs, i) -> {
            java.sql.Date ends = rs.getDate("ends_on");
            return new Tenant(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("code"),
                    rs.getString("status"), rs.getTimestamp("created_at").toInstant(), rs.getString("plan_code"),
                    rs.getString("plan_name"), rs.getBoolean("is_trial"), ends == null ? null : ends.toLocalDate(),
                    rs.getBigDecimal("list_price"), rs.getInt("duration_months"), rs.getString("currency"),
                    (Integer) rs.getObject("max_invoices_per_month"), (Integer) rs.getObject("max_devices"),
                    (Integer) rs.getObject("max_users"), (Integer) rs.getObject("max_branches"),
                    rs.getLong("invoices_today"), rs.getLong("invoices_month"), rs.getLong("devices"),
                    rs.getLong("users"), rs.getLong("branches"), rs.getLong("steps_done"));
        });
    }

    public Health health() {
        return jdbc.queryForObject("""
                select (select count(*) from security_alert where status = 'OPEN'),
                       (select count(*) from security_incident where status <> 'RESOLVED'),
                       (select count(*) from security_finding where status in ('OPEN', 'IN_PROGRESS')
                           and due_on < (now() at time zone 'Asia/Kolkata')::date)""", new MapSqlParameterSource(),
                (rs, i) -> new Health(rs.getLong(1), rs.getLong(2), rs.getLong(3)));
    }
}

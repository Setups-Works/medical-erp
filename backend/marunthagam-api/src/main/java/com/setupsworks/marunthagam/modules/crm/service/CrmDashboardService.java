package com.setupsworks.marunthagam.modules.crm.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** CRM-03: engagement at a glance. */
@Service
public class CrmDashboardService {

    public static final String VIEW = "crm.dashboard.view";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "CrmDashboard")
    public record View(int days, long activeCustomers, long refillsDue, long pointsEarned, long pointsRedeemed,
            long members, long openComplaints) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final Clock clock;

    CrmDashboardService(JdbcTemplate jdbc, PermissionChecker permissions, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public View view(int days) {
        permissions.require(VIEW);
        int window = Math.clamp(days, 1, 365);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        LocalDate from = today.minusDays(window);
        long active = count("""
                select count(distinct party_id) from sales_invoice
                 where tenant_id = ? and status = 'POSTED' and doc_date > ? and party_id is not null""",
                tenantId, from);
        // A medicine bought on two or more days is due again after the average gap; counted from 30 days late to 7 ahead.
        long refills = count("""
                select count(distinct party_id) from (
                    select i.party_id, max(i.doc_date) + ((max(i.doc_date) - min(i.doc_date))
                               / (count(distinct i.doc_date) - 1))::int as due
                      from sales_invoice i
                      join sales_line l on l.invoice_id = i.id and l.tenant_id = i.tenant_id
                     where i.tenant_id = ? and i.status = 'POSTED' and i.party_id is not null and i.doc_date > ?
                     group by i.party_id, l.item_id
                    having count(distinct i.doc_date) > 1) r
                 where due between ? and ?""", tenantId, today.minusDays(365), today.minusDays(30), today.plusDays(7));
        long earned = count("""
                select coalesce(sum(points), 0) from loyalty_entry
                 where tenant_id = ? and entry_type = 'EARN' and created_at >= ?::date""", tenantId, from);
        long redeemed = count("""
                select coalesce(-sum(points), 0) from loyalty_entry
                 where tenant_id = ? and entry_type = 'REDEEM' and created_at >= ?::date""", tenantId, from);
        long members = count("""
                select count(distinct party_id) from membership
                 where tenant_id = ? and status = 'ACTIVE' and starts_on <= ? and ends_on >= ?""",
                tenantId, today, today);
        long complaints = count("select count(*) from complaint where tenant_id = ? and status <> 'RESOLVED'",
                tenantId);
        return new View(window, active, refills, earned, redeemed, members, complaints);
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
}

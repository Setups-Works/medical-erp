package com.setupsworks.marunthagam.modules.crm.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Severity;

/** CRM-08 renewal reminders to the staff who manage memberships (nothing is sent to the customer). */
@Service
class MembershipRenewalAlertSource implements AlertSource {

    static final String CODE = "MEMBERSHIP_RENEWAL";

    private final JdbcTemplate jdbc;
    private final AlertRecipients recipients;

    MembershipRenewalAlertSource(JdbcTemplate jdbc, AlertRecipients recipients) {
        this.jdbc = jdbc;
        this.recipients = recipients;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<Finding> scan(UUID tenantId, Integer threshold, LocalDate today, Instant now) {
        List<UUID> people = recipients.holdersOf(tenantId, MembershipService.MANAGE);
        return jdbc.query("""
                select m.id, m.ends_on, m.plan_name, p.name from membership m
                  join party p on p.id = m.party_id and p.tenant_id = m.tenant_id
                 where m.tenant_id = ? and m.status = 'ACTIVE' and m.ends_on between ? and ?""",
                (rs, i) -> new Finding(rs.getString("id"), people,
                        new Notice(CODE, Severity.WARNING,
                                AlertSource.cut("Membership ending: " + rs.getString("name"), 120),
                                AlertSource.cut(rs.getString("name") + "'s " + rs.getString("plan_name")
                                        + " membership ends on " + rs.getObject("ends_on", LocalDate.class) + ".", 500),
                                "/crm/memberships")),
                tenantId, today, today.plusDays(threshold == null ? 15 : threshold));
    }
}

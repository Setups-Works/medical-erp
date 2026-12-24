package com.setupsworks.marunthagam.modules.crm.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/** PTY-09: customers who buy the same medicine again and again, and are about due. */
@Service
public class RefillService {

    public static final String MANAGE = "crm.refill.manage";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "RefillDue")
    public record Due(UUID partyId, String customer, LocalDate dueDate, long medicines, boolean consent,
            String lastStatus) {
    }

    @Schema(name = "RefillBook")
    public record Book(boolean connected, String template, int daysBefore, boolean automatic, List<Due> items) {
    }

    @Schema(name = "RefillSettingsRequest")
    public record Update(@Pattern(regexp = "[a-z0-9_]{1,80}") String template, @Min(0) @Max(30) int daysBefore,
            boolean automatic) {
    }

    private final JdbcTemplate jdbc;
    private final MessageSettingService settings;
    private final CrmMessenger messenger;
    private final PermissionChecker permissions;
    private final Clock clock;

    RefillService(JdbcTemplate jdbc, MessageSettingService settings, CrmMessenger messenger,
            PermissionChecker permissions, Clock clock) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.messenger = messenger;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Book book() {
        permissions.require(MANAGE);
        return read(TenantContext.requireTenantId());
    }

    private Book read(UUID tenantId) {
        var s = settings.read(tenantId);
        return new Book(messenger.enabled(), s.refillTemplate(), s.refillDaysBefore(), s.refillAuto(),
                due(tenantId, s.refillDaysBefore()));
    }

    /** Due again after the average gap between purchases; from 30 days late to the chosen days ahead. */
    private List<Due> due(UUID tenantId, int daysBefore) {
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        return jdbc.query("""
                select r.party_id, p.name, coalesce(w.whatsapp_opt_in, false) as whatsapp_opt_in, min(r.due) as due, count(*) as medicines,
                       (select l.status from crm_message_log l
                         where l.tenant_id = ? and l.party_id = r.party_id and l.kind = 'REFILL'
                         order by l.created_at desc limit 1) as last_status
                  from (select i.party_id, max(i.doc_date) + ((max(i.doc_date) - min(i.doc_date))
                               / (count(distinct i.doc_date) - 1))::int as due
                          from sales_invoice i
                          join sales_line sl on sl.invoice_id = i.id and sl.tenant_id = i.tenant_id
                         where i.tenant_id = ? and i.status = 'POSTED' and i.party_id is not null and i.doc_date > ?
                         group by i.party_id, sl.item_id
                        having count(distinct i.doc_date) > 1) r
                  join party p on p.id = r.party_id and p.tenant_id = ? and p.party_type = 'CUSTOMER'
                  left join party_reminder_rule w on w.party_id = p.id and w.tenant_id = p.tenant_id
                 where r.due between ? and ?
                 group by r.party_id, p.name, w.whatsapp_opt_in
                 order by due, p.name limit 500""",
                (rs, i) -> new Due(rs.getObject("party_id", UUID.class), rs.getString("name"),
                        rs.getObject("due", LocalDate.class), rs.getLong("medicines"),
                        rs.getBoolean("whatsapp_opt_in"), rs.getString("last_status")),
                tenantId, tenantId, today.minusDays(365), tenantId, today.minusDays(30), today.plusDays(daysBefore));
    }

    @Transactional
    public Book update(Update in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String template = in.template() == null || in.template().isBlank() ? null : in.template();
        settings.requireApproved(tenantId, template, "template");
        var s = settings.read(tenantId);
        settings.write(tenantId, new MessageSettingService.Settings(template, in.daysBefore(),
                in.automatic() && template != null, s.birthdayTemplate(), s.anniversaryTemplate(), s.greetingAuto()));
        return read(tenantId);
    }

    /** Sends to everyone due now who has not been told about this due date. */
    @Transactional
    public Book send() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        sendDue(tenantId);
        return read(tenantId);
    }

    void sendDue(UUID tenantId) {
        var s = settings.read(tenantId);
        // Without a connection nothing is recorded, so the reminders are still sent once there is one.
        if (s.refillTemplate() == null || !messenger.enabled()) {
            return;
        }
        for (Due d : due(tenantId, s.refillDaysBefore())) {
            if (d.consent()) {
                messenger.send(tenantId, d.partyId(), "REFILL", d.dueDate().toString(), null, s.refillTemplate());
            }
        }
    }
}

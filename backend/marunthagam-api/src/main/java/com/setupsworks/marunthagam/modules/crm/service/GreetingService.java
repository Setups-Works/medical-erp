package com.setupsworks.marunthagam.modules.crm.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** CRM-12: birthday, anniversary and festival greetings, only to customers who agreed to WhatsApp. */
@Service
public class GreetingService {

    public static final String MANAGE = "crm.greeting.manage";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int FESTIVAL_AUDIENCE = 500;

    @Schema(name = "Festival")
    public record Festival(UUID id, String name, LocalDate date, String template) {
    }

    @Schema(name = "Occasion")
    public record Occasion(UUID partyId, String customer, LocalDate birthDate, LocalDate anniversaryDate,
            boolean consent) {
    }

    @Schema(name = "GreetingBook")
    public record Book(boolean connected, String birthdayTemplate, String anniversaryTemplate, boolean automatic,
            List<Festival> festivals, List<Occasion> occasions, long sent, long notSent) {
    }

    @Schema(name = "GreetingSettingsRequest")
    public record Update(@Pattern(regexp = "[a-z0-9_]{1,80}") String birthdayTemplate,
            @Pattern(regexp = "[a-z0-9_]{1,80}") String anniversaryTemplate, boolean automatic) {
    }

    @Schema(name = "OccasionRequest")
    public record SaveOccasion(@NotNull UUID partyId, @Past LocalDate birthDate, @Past LocalDate anniversaryDate) {
    }

    @Schema(name = "FestivalRequest")
    public record SaveFestival(@NotNull UUID id, @NotBlank @Size(max = 100) String name, @NotNull LocalDate date,
            @NotBlank @Pattern(regexp = "[a-z0-9_]{1,80}") String template) {
    }

    private final JdbcTemplate jdbc;
    private final MessageSettingService settings;
    private final CrmMessenger messenger;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    GreetingService(JdbcTemplate jdbc, MessageSettingService settings, CrmMessenger messenger,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.messenger = messenger;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Book book() {
        permissions.require(MANAGE);
        return read(TenantContext.requireTenantId());
    }

    private Book read(UUID tenantId) {
        var s = settings.read(tenantId);
        String count = "select count(*) from crm_message_log where tenant_id = ?"
                + " and kind in ('BIRTHDAY', 'ANNIVERSARY', 'FESTIVAL') and status ";
        return new Book(messenger.enabled(), s.birthdayTemplate(), s.anniversaryTemplate(), s.greetingAuto(),
                jdbc.query("select * from festival where tenant_id = ? order by on_date desc limit 200",
                        (rs, i) -> new Festival(rs.getObject("id", UUID.class), rs.getString("name"),
                                rs.getObject("on_date", LocalDate.class), rs.getString("template")),
                        tenantId),
                jdbc.query("""
                        select o.*, p.name, coalesce(w.whatsapp_opt_in, false) as whatsapp_opt_in from customer_occasion o
                          join party p on p.id = o.party_id and p.tenant_id = o.tenant_id
                          left join party_reminder_rule w on w.party_id = p.id and w.tenant_id = p.tenant_id
                         where o.tenant_id = ? order by lower(p.name) limit 500""",
                        (rs, i) -> new Occasion(rs.getObject("party_id", UUID.class), rs.getString("name"),
                                rs.getObject("birth_date", LocalDate.class),
                                rs.getObject("anniversary_date", LocalDate.class), rs.getBoolean("whatsapp_opt_in")),
                        tenantId),
                jdbc.queryForObject(count + "= 'SENT'", Long.class, tenantId),
                jdbc.queryForObject(count + "<> 'SENT'", Long.class, tenantId));
    }

    @Transactional
    public Book update(Update in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String birthday = blankToNull(in.birthdayTemplate());
        String anniversary = blankToNull(in.anniversaryTemplate());
        settings.requireApproved(tenantId, birthday, "birthdayTemplate");
        settings.requireApproved(tenantId, anniversary, "anniversaryTemplate");
        var s = settings.read(tenantId);
        settings.write(tenantId, new MessageSettingService.Settings(s.refillTemplate(), s.refillDaysBefore(),
                s.refillAuto(), birthday, anniversary, in.automatic()));
        return read(tenantId);
    }

    @Transactional
    public Book saveOccasion(SaveOccasion in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.birthDate() == null && in.anniversaryDate() == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CRM_OCCASION_EMPTY", "Enter a birthday or anniversary.")
                    .setProperty("field", "birthDate");
        }
        if (jdbc.queryForObject(
                "select count(*) from party where tenant_id = ? and id = ? and party_type = 'CUSTOMER'", Long.class,
                tenantId, in.partyId()) == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "CRM_CUSTOMER_NOT_FOUND", "We couldn’t find that customer.");
        }
        jdbc.update("""
                insert into customer_occasion (tenant_id, party_id, birth_date, anniversary_date, updated_at,
                    updated_by)
                values (?, ?, ?, ?, ?, ?)
                on conflict (tenant_id, party_id) do update set birth_date = excluded.birth_date,
                    anniversary_date = excluded.anniversary_date, updated_at = excluded.updated_at,
                    updated_by = excluded.updated_by""",
                tenantId, in.partyId(), in.birthDate(), in.anniversaryDate(), Timestamp.from(clock.instant()),
                TenantContext.userId().orElse(null));
        // The dates are personal data: the audit entry names the change, not the dates.
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_OCCASION, in.partyId(),
                "Saved a customer's greeting dates"));
        return read(tenantId);
    }

    @Transactional
    public Book saveFestival(SaveFestival in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        settings.requireApproved(tenantId, in.template(), "template");
        if (jdbc.update("""
                insert into festival (id, tenant_id, name, on_date, template, created_at, created_by)
                values (?, ?, ?, ?, ?, ?, ?) on conflict do nothing""",
                in.id(), tenantId, in.name().strip(), in.date(), in.template(), Timestamp.from(clock.instant()),
                TenantContext.userId().orElse(null)) > 0) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FESTIVAL, in.id(),
                    "Added the festival " + in.name().strip()));
        }
        return read(tenantId);
    }

    @Transactional
    public Book send() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        sendToday(tenantId);
        return read(tenantId);
    }

    /** Today's greetings; each customer gets one for an occasion, once a year. */
    void sendToday(UUID tenantId) {
        if (!messenger.enabled()) {
            return;
        }
        var s = settings.read(tenantId);
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        dated(tenantId, today, "birth_date", "BIRTHDAY", s.birthdayTemplate());
        dated(tenantId, today, "anniversary_date", "ANNIVERSARY", s.anniversaryTemplate());
        List<Festival> festivals = jdbc.query("select * from festival where tenant_id = ? and on_date = ?",
                (rs, i) -> new Festival(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getObject("on_date", LocalDate.class), rs.getString("template")),
                tenantId, today);
        for (Festival f : festivals) {
            // Those not yet greeted, so a large list is covered over several runs.
            jdbc.queryForList("""
                    select p.id from party p where p.tenant_id = ? and p.party_type = 'CUSTOMER'
                       and exists (select 1 from party_reminder_rule w where w.tenant_id = p.tenant_id
                               and w.party_id = p.id and w.whatsapp_opt_in)
                       and not exists (select 1 from crm_message_log l where l.tenant_id = p.tenant_id
                               and l.party_id = p.id and l.kind = 'FESTIVAL' and l.ref_key = ?)
                     limit ?""", UUID.class, tenantId, f.id().toString(), FESTIVAL_AUDIENCE)
                    .forEach(party -> messenger.send(tenantId, party, "FESTIVAL", f.id().toString(), null,
                            f.template()));
        }
    }

    /** {@code column} is one of two fixed names, never input. A 29 February date is greeted on 28 February. */
    private void dated(UUID tenantId, LocalDate today, String column, String kind, String template) {
        if (template == null) {
            return;
        }
        boolean leapStandIn = today.getMonthValue() == 2 && today.getDayOfMonth() == 28 && !today.isLeapYear();
        String sql = "select party_id from customer_occasion where tenant_id = ?"
                + " and extract(month from " + column + ") = ? and (extract(day from " + column + ") = ?"
                + " or (? and extract(day from " + column + ") = 29))";
        jdbc.queryForList(sql, UUID.class, tenantId, today.getMonthValue(), today.getDayOfMonth(), leapStandIn)
                .forEach(party -> messenger.send(tenantId, party, kind, String.valueOf(today.getYear()), null,
                        template));
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v;
    }
}

package com.setupsworks.marunthagam.modules.crm.service;

import java.sql.Array;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * NTF-06: dose-time reminders on WhatsApp, only for a patient who said yes (the consent and who gave it, the patient or a
 * guardian, are recorded; it can be withdrawn, which stops the messages and erases the medicine's name). The medicine name
 * is sealed; it goes into a message only if the business switched that on, otherwise the message names no medicine. Off
 * until the business switches it on with an approved template (placeholders: name, medicine, time). Needs crm.dose.view to
 * read and crm.dose.manage to change.
 */
@Service
public class DoseReminderService {

    public static final String VIEW = "crm.dose.view";
    public static final String MANAGE = "crm.dose.manage";
    private static final Pattern TIME = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    @Schema(name = "DoseSettings")
    public record Settings(boolean enabled, String template, boolean nameMedicine, boolean sealingReady, boolean whatsappConnected) {
    }

    @Schema(name = "DosePlan")
    public record Plan(UUID id, UUID partyId, String patientName, String medicine, List<String> times, LocalDate startDate, LocalDate endDate, String consentGivenBy,
            Instant consentAt, Instant withdrawnAt, boolean active, boolean whatsappConsent, Instant lastSentAt, long version) {
    }

    @Schema(name = "DosePlanPage")
    public record Page(List<Plan> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "DoseMessage")
    public record Message(Instant at, String status, String reason) {
    }

    @Schema(name = "DosePlanRequest")
    public record Create(UUID id, UUID partyId, String medicine, List<String> times, LocalDate startDate, LocalDate endDate, boolean consent, String consentGivenBy) {
    }

    @Schema(name = "DosePlanChange")
    public record Change(String medicine, List<String> times, LocalDate endDate, boolean active) {
    }

    private final JdbcTemplate jdbc;
    private final SensitiveFieldCipher cipher;
    private final CrmMessenger messenger;
    private final MessageSettingService templates;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final Duration grace;

    DoseReminderService(JdbcTemplate jdbc, SensitiveFieldCipher cipher, CrmMessenger messenger, MessageSettingService templates, PermissionChecker permissions,
            AuditRecorder audit, Clock clock, @Value("${meno.crm.dose.grace-minutes:30}") int graceMinutes) {
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.messenger = messenger;
        this.templates = templates;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.grace = Duration.ofMinutes(Math.max(1, graceMinutes));
    }

    // ---------------------------------------------------------------- settings

    @Transactional(readOnly = true)
    public Settings settings() {
        permissions.require(VIEW);
        return read(TenantContext.requireTenantId());
    }

    private Settings read(UUID tenantId) {
        return jdbc.query("select enabled, template, name_medicine from crm_dose_setting where tenant_id = ?",
                (rs, i) -> new Settings(rs.getBoolean(1), rs.getString(2), rs.getBoolean(3), cipher.ready(), messenger.enabled()), tenantId)
                .stream().findFirst().orElse(new Settings(false, null, false, cipher.ready(), messenger.enabled()));
    }

    @Transactional
    public Settings save(boolean enabled, String template, boolean nameMedicine) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String t = template == null || template.isBlank() ? null : template.trim();
        if (enabled && t == null) {
            throw invalid("template", "Choose the approved template for the reminder.");
        }
        templates.requireApproved(tenantId, t, "template");
        jdbc.update("""
                insert into crm_dose_setting (tenant_id, enabled, template, name_medicine, updated_at, updated_by) values (?, ?, ?, ?, ?, ?)
                on conflict (tenant_id) do update set enabled = excluded.enabled, template = excluded.template, name_medicine = excluded.name_medicine,
                    updated_at = excluded.updated_at, updated_by = excluded.updated_by""",
                tenantId, enabled, t, nameMedicine, Timestamp.from(clock.instant()), TenantContext.userId().orElse(null));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DOSE_SETTING, tenantId,
                (enabled ? "Switched dose reminders on" : "Saved dose reminder settings (off)") + (nameMedicine ? ", naming the medicine" : "")));
        return read(tenantId);
    }

    // ---------------------------------------------------------------- plans

    private static final String PLAN_SQL = """
            select d.id, d.party_id, p.name, d.medicine_ciphertext, d.medicine_nonce, d.medicine_wrapped_key, d.medicine_key_id, d.times, d.start_date,
                   d.end_date, d.consent_given_by, d.consent_at, d.withdrawn_at, d.active, coalesce(r.whatsapp_opt_in, false),
                   (select max(l.created_at) from crm_message_log l where l.tenant_id = d.tenant_id and l.kind = 'DOSE' and l.status = 'SENT'
                      and l.ref_key like d.id::text || ':%'), d.version
              from crm_dose_plan d join party p on p.id = d.party_id
              left join party_reminder_rule r on r.tenant_id = d.tenant_id and r.party_id = d.party_id""";

    private Plan plan(UUID tenantId, ResultSet rs) throws SQLException {
        UUID id = rs.getObject(1, UUID.class);
        byte[] sealed = rs.getBytes(4);
        String medicine = sealed == null ? null : cipher.open(tenantId, id, sealed, rs.getBytes(5), rs.getBytes(6), rs.getString(7));
        Array times = rs.getArray(8);
        Timestamp withdrawn = rs.getTimestamp(13);
        Timestamp last = rs.getTimestamp(16);
        return new Plan(id, rs.getObject(2, UUID.class), rs.getString(3), medicine, Arrays.asList((String[]) times.getArray()), rs.getDate(9).toLocalDate(),
                rs.getDate(10).toLocalDate(), rs.getString(11), rs.getTimestamp(12).toInstant(), withdrawn == null ? null : withdrawn.toInstant(), rs.getBoolean(14),
                rs.getBoolean(15), last == null ? null : last.toInstant(), rs.getLong(17));
    }

    @Transactional(readOnly = true)
    public Page list(String q, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        int s = size == null ? 20 : Math.min(Math.max(size, 1), 100);
        int p = Math.max(page == null ? 0 : page, 0);
        String filter = q == null || q.isBlank() ? "" : " and lower(p.name) like ?";
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (!filter.isEmpty()) {
            args.add("%" + q.trim().toLowerCase().replace("\\", "").replace("%", "").replace("_", "") + "%");
        }
        long total = jdbc.queryForObject("select count(*) from crm_dose_plan d join party p on p.id = d.party_id where d.tenant_id = ?" + filter, Long.class, args.toArray());
        args.add(s);
        args.add((long) p * s);
        List<Plan> items = jdbc.query(PLAN_SQL + " where d.tenant_id = ?" + filter + " order by d.active desc, d.end_date, p.name, d.id limit ? offset ?", (rs, i) -> plan(tenantId, rs), args.toArray());
        return new Page(items, p, s, total, (int) ((total + s - 1) / s));
    }

    private Plan one(UUID tenantId, UUID id) {
        return jdbc.query(PLAN_SQL + " where d.tenant_id = ? and d.id = ?", (rs, i) -> plan(tenantId, rs), tenantId, id).stream().findFirst()
                .orElseThrow(DoseReminderService::notFound);
    }

    /** Medicine names on this customer's recent posted bills, to start a plan from without retyping. */
    @Transactional(readOnly = true)
    public List<String> suggestions(UUID partyId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        customer(tenantId, partyId);
        return jdbc.queryForList("""
                select l.item_name from sales_line l join sales_invoice i on i.id = l.invoice_id
                 where i.tenant_id = ? and i.party_id = ? and i.status = 'POSTED' group by l.item_name order by max(i.doc_date) desc, l.item_name limit 20""",
                String.class, tenantId, partyId);
    }

    @Transactional
    public Plan create(Create in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.id() == null) {
            throw invalid("id", "Send a client-made id so a retry doesn't make two.");
        }
        var existing = jdbc.queryForList("select id from crm_dose_plan where tenant_id = ? and id = ?", UUID.class, tenantId, in.id());
        if (!existing.isEmpty()) {
            return one(tenantId, in.id());
        }
        customer(tenantId, in.partyId());
        if (!in.consent()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CRM_DOSE_CONSENT_REQUIRED", "Reminders need the patient's yes. Tick consent once they have agreed.").setProperty("field", "consent");
        }
        String by = in.consentGivenBy() == null ? "" : in.consentGivenBy();
        if (!by.equals("PATIENT") && !by.equals("GUARDIAN")) {
            throw invalid("consentGivenBy", "Say who agreed: the patient, or a guardian for a child.");
        }
        String medicine = medicine(in.medicine());
        String[] times = times(in.times());
        LocalDate today = clock.instant().atZone(ZONE).toLocalDate();
        LocalDate start = in.startDate() == null ? today : in.startDate();
        dates(start, in.endDate(), today);
        requireSealing();
        var sealed = cipher.seal(tenantId, in.id(), medicine);
        Instant now = clock.instant();
        UUID user = TenantContext.userId().orElse(null);
        jdbc.update("""
                insert into crm_dose_plan (id, tenant_id, party_id, medicine_ciphertext, medicine_nonce, medicine_wrapped_key, medicine_key_id, times, start_date,
                    end_date, consent_given_by, consent_at, consent_by, created_at, created_by, updated_at, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, string_to_array(?, ','), ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                in.id(), tenantId, in.partyId(), sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId(), String.join(",", times), Date.valueOf(start),
                Date.valueOf(in.endDate()), by, Timestamp.from(now), user, Timestamp.from(now), user, Timestamp.from(now), user);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DOSE_PLAN, in.id(), "Set up a dose reminder, agreed by the " + by.toLowerCase(java.util.Locale.ROOT)));
        return one(tenantId, in.id());
    }

    @Transactional
    public Plan change(UUID id, long version, Change in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Plan plan = one(tenantId, id);
        if (plan.withdrawnAt() != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CRM_DOSE_WITHDRAWN", "Consent was withdrawn. Set up a new reminder if the patient agrees again.");
        }
        String medicine = medicine(in.medicine());
        String[] times = times(in.times());
        dates(plan.startDate(), in.endDate(), null);
        requireSealing();
        var sealed = cipher.seal(tenantId, id, medicine);
        int rows = jdbc.update("""
                update crm_dose_plan set medicine_ciphertext = ?, medicine_nonce = ?, medicine_wrapped_key = ?, medicine_key_id = ?, times = string_to_array(?, ','),
                    end_date = ?, active = ?, updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?""",
                sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId(), String.join(",", times), Date.valueOf(in.endDate()), in.active(),
                Timestamp.from(clock.instant()), TenantContext.userId().orElse(null), tenantId, id, version);
        if (rows == 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DOSE_PLAN, id, in.active() ? "Changed a dose reminder" : "Paused a dose reminder"));
        return one(tenantId, id);
    }

    /** The patient's no: reminders stop at once and the medicine's name is erased. Safe to repeat. */
    @Transactional
    public Plan withdraw(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Plan plan = one(tenantId, id);
        if (plan.withdrawnAt() != null) {
            return plan;
        }
        Instant now = clock.instant();
        jdbc.update("""
                update crm_dose_plan set active = false, withdrawn_at = ?, withdrawn_by = ?, medicine_ciphertext = null, medicine_nonce = null, medicine_wrapped_key = null,
                    medicine_key_id = null, updated_at = ?, version = version + 1 where tenant_id = ? and id = ?""",
                Timestamp.from(now), TenantContext.userId().orElse(null), Timestamp.from(now), tenantId, id);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DOSE_PLAN, id, "The patient withdrew consent; the reminder stopped and the medicine name was erased"));
        return one(tenantId, id);
    }

    @Transactional(readOnly = true)
    public List<Message> messages(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        one(tenantId, id);
        return jdbc.query("select created_at, status, reason from crm_message_log where tenant_id = ? and kind = 'DOSE' and ref_key like ? order by created_at desc limit 30",
                (rs, i) -> new Message(rs.getTimestamp(1).toInstant(), rs.getString(2), rs.getString(3)), tenantId, id + ":%");
    }

    // ---------------------------------------------------------------- sending

    /** Sends each due dose once. A time older than the grace period is skipped, so a late start never floods a patient. Runs in the caller's tenant context. */
    int sendDue(UUID tenantId) {
        Settings s = read(tenantId);
        if (!s.enabled() || !messenger.enabled()) {
            return 0;
        }
        var now = clock.instant().atZone(ZONE);
        LocalDate today = now.toLocalDate();
        List<Plan> plans = jdbc.query(PLAN_SQL + " where d.tenant_id = ? and d.active and d.withdrawn_at is null and ? between d.start_date and d.end_date",
                (rs, i) -> plan(tenantId, rs), tenantId, Date.valueOf(today));
        int sent = 0;
        for (Plan plan : plans) {
            for (String time : plan.times()) {
                var due = today.atTime(LocalTime.parse(time)).atZone(ZONE);
                if (due.isAfter(now) || due.plus(grace).isBefore(now)) {
                    continue;
                }
                String medicine = s.nameMedicine() && plan.medicine() != null ? plan.medicine() : "your medicine";
                if (messenger.send(tenantId, plan.partyId(), "DOSE", plan.id() + ":" + today + ":" + time, null, s.template(), List.of(medicine, time))) {
                    sent++;
                }
            }
        }
        return sent;
    }

    // ---------------------------------------------------------------- rules

    private void customer(UUID tenantId, UUID partyId) {
        if (partyId == null || jdbc.queryForObject("select count(*) from party where tenant_id = ? and id = ? and party_type = 'CUSTOMER'", Long.class, tenantId, partyId) == 0) {
            throw invalid("partyId", "Choose one of your customers.");
        }
    }

    private void requireSealing() {
        if (!cipher.ready()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CRM_DOSE_SEALING_NOT_SET", "Encryption for sensitive data isn't set up on this server, so patient medicines can't be kept.");
        }
    }

    private static String medicine(String raw) {
        String m = raw == null ? "" : raw.trim();
        if (m.isEmpty() || m.length() > 120) {
            throw invalid("medicine", "Enter the medicine's name, up to 120 characters.");
        }
        return m;
    }

    private static String[] times(List<String> raw) {
        if (raw == null || raw.isEmpty() || raw.size() > 6 || raw.stream().anyMatch(t -> t == null || !TIME.matcher(t).matches())) {
            throw invalid("times", "Give 1 to 6 times of day, like 08:00.");
        }
        return raw.stream().distinct().sorted().toArray(String[]::new);
    }

    private static void dates(LocalDate start, LocalDate end, LocalDate today) {
        if (end == null || end.isBefore(start) || end.isAfter(start.plusDays(366))) {
            throw invalid("endDate", "The last day must be on or after the first, within a year.");
        }
        if (today != null && end.isBefore(today)) {
            throw invalid("endDate", "The last day is already over.");
        }
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CRM_DOSE_NOT_FOUND", "We couldn’t find that reminder.");
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "CRM_DOSE_INVALID", message).setProperty("field", field);
    }
}

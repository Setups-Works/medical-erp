package com.setupsworks.marunthagam.modules.reporting.service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ExportSource;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.reporting.repository.ExportStore;
import com.setupsworks.marunthagam.modules.reporting.repository.ExportStore.Job;
import com.setupsworks.marunthagam.modules.reporting.repository.ExportStore.Schedule;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Scheduled exports by email (RPT-11): a report, in CSV, Excel or PDF, sent to up to ten addresses every day, week or month at an hour of the day (India time), for a period counted back from the day it runs. It
 * runs as the person who set it up, with their permissions; if they no longer have them (or are disabled) the schedule is paused and says so. Data that needs approval (restricted classes, SEC-11) is never
 * scheduled, because the email leaves the system without a second pair of eyes. Each run is also an export job, so the history shows it and the file is kept.
 */
@Service
public class ExportScheduleService {

    private static final Logger log = LoggerFactory.getLogger(ExportScheduleService.class);

    static final String SCHEDULE = "reporting.export.schedule";
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s,;]{1,64}@[^@\\s,;]{1,190}\\.[^@\\s,;.]{2,}$");
    private static final Set<String> PERIODS = Set.of("DAY", "WEEK", "MONTH_TO_DATE", "PREVIOUS_MONTH");
    private static final Set<String> FREQUENCIES = Set.of("DAILY", "WEEKLY", "MONTHLY");
    private static final Set<String> SCHEDULE_FILTERS = Set.of("q", "branchId");
    private static final TypeReference<Map<String, String>> MAP = new TypeReference<>() { };
    private static final TypeReference<List<String>> LIST = new TypeReference<>() { };

    @Schema(name = "ExportScheduleRequest")
    public record Request(UUID id, String name, String sourceCode, String format, Map<String, String> filters, String period, String frequency, Integer runDay, Integer runHour, List<String> recipients, Boolean active) {
    }

    @Schema(name = "ExportSchedule")
    public record View(String id, String name, String sourceCode, String sourceLabel, String format, Map<String, String> filters, String period, String frequency, Integer runDay, int runHour, List<String> recipients,
            boolean active, Instant nextRunAt, Instant lastRunAt, String lastStatus, String lastMessage, String createdBy, boolean mine, long version) {
    }

    private final ExportStore store;
    private final ExportSources sources;
    private final ExportCentreService centre;
    private final ExportCentreProperties properties;
    private final PermissionChecker permissions;
    private final FileStore files;
    private final EmailSender email;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;
    private final TransactionTemplate tx;

    ExportScheduleService(ExportStore store, ExportSources sources, ExportCentreService centre, ExportCentreProperties properties, PermissionChecker permissions, FileStore files,
            EmailSender email, AuditRecorder audit, JsonMapper json, Clock clock, PlatformTransactionManager transactionManager) {
        this.store = store;
        this.sources = sources;
        this.centre = centre;
        this.properties = properties;
        this.permissions = permissions;
        this.files = files;
        this.email = email;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public List<View> list() {
        permissions.require(ExportCentreService.VIEW);
        return store.schedules(TenantContext.requireTenantId(), permissions.has(ExportCentreService.MANAGE) ? null : me()).stream().map(this::view).toList();
    }

    public View create(Request r) {
        permissions.require(SCHEDULE);
        UUID tenantId = TenantContext.requireTenantId();
        Checked c = check(r);
        if (r.id() == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_ID_REQUIRED", "Reload the page and try again.");
        }
        var existing = store.findSchedule(tenantId, r.id());
        if (existing.isPresent()) {
            return view(existing.get());
        }
        if (store.schedulesCount(tenantId) >= properties.maxSchedules()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EXPORT_SCHEDULE_LIMIT", "You can have at most " + properties.maxSchedules() + " schedules. Remove one first.");
        }
        Instant now = clock.instant();
        tx.executeWithoutResult(status -> {
            store.insertSchedule(tenantId, r.id(), c.name(), c.source().code(), c.format(), c.filtersJson(), c.period(), c.frequency(), c.runDay(), c.runHour(), c.recipientsJson(),
                    next(c.frequency(), c.runDay(), c.runHour(), now), me(), now);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.EXPORT_SCHEDULE, r.id(), "Scheduled " + c.source().label() + " by email (" + c.frequency().toLowerCase(Locale.ROOT) + ")")
                    .after(Map.of("recipients", c.recipients().size(), "format", c.format())));
        });
        return view(find(r.id()));
    }

    public View update(UUID id, long version, Request r) {
        permissions.require(SCHEDULE);
        UUID tenantId = TenantContext.requireTenantId();
        Schedule current = find(id);
        mine(current);
        Request merged = new Request(id, r.name(), current.sourceCode(), r.format(), r.filters(), r.period(), r.frequency(), r.runDay(), r.runHour(), r.recipients(), r.active());
        Checked c = check(merged);
        Instant now = clock.instant();
        boolean active = r.active() == null || r.active();
        boolean moved = Boolean.TRUE.equals(tx.execute(status -> {
            boolean ok = store.updateSchedule(tenantId, id, version, c.name(), c.format(), c.filtersJson(), c.period(), c.frequency(), c.runDay(), c.runHour(), c.recipientsJson(), active,
                    next(c.frequency(), c.runDay(), c.runHour(), now), now, me());
            if (ok) {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EXPORT_SCHEDULE, id, (active ? "Changed" : "Paused") + " the scheduled export " + c.name()));
            }
            return ok;
        }));
        if (!moved) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return view(find(id));
    }

    public void delete(UUID id) {
        permissions.require(SCHEDULE);
        Schedule current = find(id);
        mine(current);
        tx.executeWithoutResult(status -> {
            store.deleteSchedule(TenantContext.requireTenantId(), id);
            audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.EXPORT_SCHEDULE, id, "Removed the scheduled export " + current.name()));
        });
    }

    // ---------------------------------------------------------------- running (the job calls this as the schedule's owner)

    /** Sends one due schedule; never throws, because one schedule failing must not stop the others. */
    void runDue(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        Schedule s = store.findSchedule(tenantId, id).orElse(null);
        if (s == null || !s.active()) {
            return;
        }
        Instant now = clock.instant();
        Instant next = next(s.frequency(), s.runDay(), s.runHour(), now);
        try {
            ExportSource source = sources.find(s.sourceCode()).orElse(null);
            if (source == null || !permissions.has(source.permission()) || !permissions.has(SCHEDULE) || store.highestClass(List.of(s.sourceCode())).approvalRequired()) {
                pause(tenantId, s, "The person who set this up can no longer export this data, so it was paused.", now, next);
                return;
            }
            if (!email.enabled()) {
                store.markRun(tenantId, id, "FAILED", "Email is not set up for this system, so nothing was sent.", now, next);
                return;
            }
            Map<String, String> filters = new LinkedHashMap<>(json.readValue(s.filters(), MAP));
            LocalDate today = LocalDate.ofInstant(now, ExportCentreService.INDIA);
            period(s.period(), today, filters);
            UUID jobId = UUID.randomUUID();
            tx.executeWithoutResult(status -> store.insertJob(tenantId, jobId, source.master() ? "MASTER" : "REPORT", source.code(), s.format(), json.writeValueAsString(filters), "APPROVED",
                    store.highestClass(List.of(source.code())).code(), s.id(), me(), now));
            Job job = centre.execute(store.findJob(tenantId, jobId).orElseThrow());
            if (!job.status().equals("READY")) {
                store.markRun(tenantId, id, "FAILED", job.message(), now, next);
                return;
            }
            var file = files.get(job.fileId()).orElseThrow();
            if (file.bytes().length > properties.maxEmailBytes()) {
                store.markRun(tenantId, id, "FAILED", "The file is too big to email. Narrow the filters or choose a shorter period.", now, next);
                return;
            }
            List<String> to = json.readValue(s.recipients(), LIST);
            for (String address : to) {
                email.send(new EmailSender.OutgoingEmail(address, s.name(), "Your scheduled export \"" + s.name() + "\" is attached (" + source.label() + ", " + job.rowCount() + " rows).\n\nSent automatically by Marunthagam.",
                        null, null, List.of(new EmailSender.Attachment(job.fileName(), file.info().kind().contentType(), file.bytes())))
                        .using("SCHEDULED_EXPORT", EmailSender.values("schedule", s.name(), "report", source.label(), "rows", job.rowCount())));
            }
            store.markRun(tenantId, id, "SENT", "Sent to " + to.size() + (to.size() == 1 ? " address." : " addresses."), now, next);
        } catch (RuntimeException e) {
            log.error("scheduled export {} failed for tenant {}", id, tenantId, e);
            store.markRun(tenantId, id, "FAILED", "We couldn’t send this export. It will try again next time.", now, next);
        }
    }

    private void pause(UUID tenantId, Schedule s, String message, Instant now, Instant next) {
        tx.executeWithoutResult(status -> {
            store.markRun(tenantId, s.id(), "SKIPPED", message, now, next);
            store.deactivate(tenantId, s.id());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EXPORT_SCHEDULE, s.id(), "Paused the scheduled export " + s.name() + ": " + message));
        });
    }

    /** The dates a period means on the day it runs (India time); the from / to the sources take. */
    static void period(String period, LocalDate today, Map<String, String> into) {
        LocalDate from;
        LocalDate to;
        switch (period) {
            case "WEEK" -> {
                from = today.minusDays(7);
                to = today.minusDays(1);
            }
            case "MONTH_TO_DATE" -> {
                from = today.withDayOfMonth(1);
                to = today.getDayOfMonth() == 1 ? today : today.minusDays(1);
            }
            case "PREVIOUS_MONTH" -> {
                LocalDate first = today.withDayOfMonth(1).minusMonths(1);
                from = first;
                to = first.withDayOfMonth(first.lengthOfMonth());
            }
            default -> {
                from = today.minusDays(1);
                to = from;
            }
        }
        into.put("from", from.toString());
        into.put("to", to.toString());
        into.put("asOf", today.toString());
    }

    /** The next time after {@code after} that the rhythm fires (India time). */
    static Instant next(String frequency, Integer runDay, int runHour, Instant after) {
        ZonedDateTime z = after.atZone(ExportCentreService.INDIA);
        ZonedDateTime t = z.withHour(runHour).withMinute(0).withSecond(0).withNano(0);
        switch (frequency) {
            case "WEEKLY" -> {
                while (t.getDayOfWeek() != DayOfWeek.of(runDay) || !t.isAfter(z)) {
                    t = t.plusDays(1);
                }
            }
            case "MONTHLY" -> {
                t = t.withDayOfMonth(runDay);
                if (!t.isAfter(z)) {
                    t = t.plusMonths(1);
                }
            }
            default -> {
                if (!t.isAfter(z)) {
                    t = t.plusDays(1);
                }
            }
        }
        return t.toInstant();
    }

    // ---------------------------------------------------------------- checks

    private record Checked(String name, ExportSource source, String format, String filtersJson, String period, String frequency, Integer runDay, int runHour, List<String> recipients, String recipientsJson) {
    }

    private Checked check(Request r) {
        String name = r.name() == null ? "" : r.name().trim();
        if (name.isEmpty() || name.length() > 80) {
            throw bad("name", "Enter a name of 1 to 80 characters.");
        }
        ExportSource source = sources.find(r.sourceCode() == null ? "" : r.sourceCode()).orElseThrow(() -> bad("sourceCode", "Choose a report from the list."));
        permissions.require(source.permission());
        if (store.highestClass(List.of(source.code())).approvalRequired()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EXPORT_SCHEDULE_RESTRICTED", "This report has restricted data, which can’t be emailed on a schedule. Export it here instead.").setProperty("field", "sourceCode");
        }
        String format = r.format() == null ? "" : r.format().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("CSV", "XLSX", "PDF").contains(format)) {
            throw bad("format", "Choose CSV, Excel or PDF.");
        }
        String period = r.period() == null ? "" : r.period();
        if (!PERIODS.contains(period)) {
            throw bad("period", "Choose a period from the list.");
        }
        String frequency = r.frequency() == null ? "" : r.frequency();
        if (!FREQUENCIES.contains(frequency)) {
            throw bad("frequency", "Choose how often from the list.");
        }
        Integer runDay = r.runDay();
        if (frequency.equals("DAILY")) {
            runDay = null;
        } else if (runDay == null || runDay < 1 || runDay > (frequency.equals("WEEKLY") ? 7 : 28)) {
            throw bad("runDay", frequency.equals("WEEKLY") ? "Choose a day of the week." : "Choose a day from 1 to 28.");
        }
        if (r.runHour() == null || r.runHour() < 0 || r.runHour() > 23) {
            throw bad("runHour", "Choose an hour from 0 to 23.");
        }
        Map<String, String> filters = new LinkedHashMap<>();
        if (r.filters() != null) {
            for (var e : r.filters().entrySet()) {
                if (e.getValue() == null || e.getValue().isBlank()) {
                    continue;
                }
                if (!SCHEDULE_FILTERS.contains(e.getKey()) || !source.params().contains(e.getKey())) {
                    throw bad(e.getKey(), "A schedule can filter by branch and search only; the dates come from the period.");
                }
                if (e.getValue().trim().length() > 100) {
                    throw bad(e.getKey(), "That is too long.");
                }
                if (e.getKey().equals("q") && e.getValue().trim().length() < 2) {
                    throw bad("q", "Type at least 2 letters to search.");
                }
                filters.put(e.getKey(), e.getValue().trim());
            }
        }
        new ExportSource.Params(filters).uuid("branchId");
        Set<String> to = new LinkedHashSet<>();
        if (r.recipients() != null) {
            for (String a : r.recipients()) {
                String address = a == null ? "" : a.trim().toLowerCase(Locale.ROOT);
                if (!EMAIL.matcher(address).matches() || address.length() > 254) {
                    throw bad("recipients", "Enter valid email addresses.");
                }
                to.add(address);
            }
        }
        if (to.isEmpty() || to.size() > 10) {
            throw bad("recipients", "Enter 1 to 10 email addresses.");
        }
        List<String> list = new ArrayList<>(to);
        return new Checked(name, source, format, json.writeValueAsString(filters), period, frequency, runDay, r.runHour(), list, json.writeValueAsString(list));
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_SCHEDULE_INVALID", message).setProperty("field", field);
    }

    private UUID me() {
        return TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED, "COMMON_UNAUTHENTICATED", "Sign in to continue."));
    }

    private Schedule find(UUID id) {
        return store.findSchedule(TenantContext.requireTenantId(), id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "EXPORT_SCHEDULE_NOT_FOUND", "We couldn’t find that schedule."));
    }

    private void mine(Schedule s) {
        if (!s.createdBy().equals(me()) && !permissions.has(ExportCentreService.MANAGE)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
        }
    }

    private View view(Schedule s) {
        Map<String, String> filters;
        List<String> to;
        try {
            filters = json.readValue(s.filters(), MAP);
            to = json.readValue(s.recipients(), LIST);
        } catch (RuntimeException e) {
            filters = Map.of();
            to = List.of();
        }
        String label = sources.find(s.sourceCode()).map(ExportSource::label).orElse(s.sourceCode());
        return new View(s.id().toString(), s.name(), s.sourceCode(), label, s.format(), filters, s.period(), s.frequency(), s.runDay(), s.runHour(), to, s.active(), s.nextRunAt(), s.lastRunAt(), s.lastStatus(),
                s.lastMessage(), s.createdByName(), s.createdBy().equals(me()), s.version());
    }
}

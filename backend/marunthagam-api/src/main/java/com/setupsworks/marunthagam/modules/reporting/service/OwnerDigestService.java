package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.api.CashPosition;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.reporting.repository.OwnerDigestStore;
import com.setupsworks.marunthagam.modules.reporting.repository.OwnerDigestStore.Setting;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Owner daily digest (/admin/notifications/digest, NTF-07): from the chosen hour of the evening (India time) the day's summary is sent once to the email addresses and WhatsApp numbers the owner chose.
 * The figures are the ones the owner's home dashboard shows (sales, collections, purchases, low stock, near expiry) plus the cash and bank balance, what customers owe overdue and today's exceptions; a section
 * the person may not see, or whose data does not exist, says so instead of showing 0. A scheduled send runs as the person who saved the setting (their permissions; a disabled person turns it off) and is claimed
 * once per day, so a restart never sends twice; "Send now" sends today's digest at once. Every send is a row of the log (numbers and addresses masked). Needs reporting.digest.view / .manage.
 */
@Service
@EnableConfigurationProperties(OwnerDigestProperties.class)
public class OwnerDigestService {

    private static final Logger log = LoggerFactory.getLogger(OwnerDigestService.class);

    public static final String VIEW = "reporting.digest.view";
    public static final String MANAGE = "reporting.digest.manage";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s,;]{1,64}@[^@\\s,;]{1,190}\\.[^@\\s,;.]{2,}$");
    private static final Pattern MOBILE = Pattern.compile("^[6-9][0-9]{9}$");
    private static final TypeReference<List<String>> LIST = new TypeReference<>() { };
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    @Schema(name = "OwnerDigestSection")
    public record SectionOption(String code, String label) {
    }

    @Schema(name = "OwnerDigestSettings")
    public record Settings(boolean enabled, int sendHour, List<String> sections, boolean viaEmail, List<String> emailTo, boolean viaWhatsapp, List<String> whatsappTo, boolean saved, Long version, LocalDate lastSentFor,
            List<SectionOption> sectionOptions, boolean emailReady, boolean whatsappReady, boolean canManage) {
    }

    /** {@code whatsappTo} are the 10-digit mobile numbers (the +91 is added). */
    @Schema(name = "OwnerDigestRequest")
    public record SaveRequest(Boolean enabled, Integer sendHour, List<String> sections, Boolean viaEmail, List<String> emailTo, Boolean viaWhatsapp, List<String> whatsappTo) {
    }

    @Schema(name = "OwnerDigestLine")
    public record Line(String code, String label, String value, String note, boolean available) {
    }

    @Schema(name = "OwnerDigestPreview")
    public record Preview(LocalDate day, String subject, List<Line> lines, String text) {
    }

    @Schema(name = "OwnerDigestSendResult")
    public record SendResult(int sent, int failed, List<RunView> runs) {
    }

    @Schema(name = "OwnerDigestRun")
    public record RunView(String id, LocalDate day, String trigger, String channel, String to, String status, String message, Instant at) {
    }

    @Schema(name = "OwnerDigestRunPage")
    public record RunPage(List<RunView> items, int page, int size, long totalItems, int totalPages) {
    }

    private final OwnerDigestStore store;
    private final OwnerDigestProperties properties;
    private final HomeDashboardService dashboard;
    private final PartyBalancesService balances;
    private final ExceptionReportService exceptions;
    private final CashPosition cash;
    private final EmailSender email;
    private final WhatsAppSender whatsapp;
    private final com.setupsworks.marunthagam.modules.reporting.repository.ExportStore people;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;
    private final TransactionTemplate tx;

    OwnerDigestService(OwnerDigestStore store, OwnerDigestProperties properties, HomeDashboardService dashboard, PartyBalancesService balances, ExceptionReportService exceptions, CashPosition cash, EmailSender email,
            WhatsAppSender whatsapp, com.setupsworks.marunthagam.modules.reporting.repository.ExportStore people, PermissionChecker permissions, AuditRecorder audit, JsonMapper json, Clock clock, PlatformTransactionManager transactionManager) {
        this.store = store;
        this.properties = properties;
        this.dashboard = dashboard;
        this.balances = balances;
        this.exceptions = exceptions;
        this.cash = cash;
        this.email = email;
        this.whatsapp = whatsapp;
        this.people = people;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ---------------------------------------------------------------- settings

    public Settings settings() {
        permissions.require(VIEW);
        return view(store.find(TenantContext.requireTenantId()).orElse(null));
    }

    public Settings save(Long version, SaveRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        List<String> allSections = store.sections().stream().map(OwnerDigestStore.Section::code).toList();
        boolean enabled = Boolean.TRUE.equals(r == null ? null : r.enabled());
        int hour = r == null || r.sendHour() == null ? 20 : r.sendHour();
        if (hour < 0 || hour > 23) {
            throw bad("sendHour", "Choose an hour from 0 to 23.");
        }
        Set<String> chosen = new LinkedHashSet<>();
        if (r != null && r.sections() != null) {
            for (String s : r.sections()) {
                if (s == null || !allSections.contains(s)) {
                    throw bad("sections", "Choose the sections from the list.");
                }
                chosen.add(s);
            }
        }
        if (chosen.isEmpty()) {
            throw bad("sections", "Choose at least one section.");
        }
        List<String> sections = allSections.stream().filter(chosen::contains).toList();
        boolean viaEmail = Boolean.TRUE.equals(r.viaEmail());
        boolean viaWhatsapp = Boolean.TRUE.equals(r.viaWhatsapp());
        Set<String> emails = new LinkedHashSet<>();
        for (String a : r.emailTo() == null ? List.<String>of() : r.emailTo()) {
            String address = a == null ? "" : a.trim().toLowerCase(Locale.ROOT);
            if (!EMAIL.matcher(address).matches() || address.length() > 254) {
                throw bad("emailTo", "Enter valid email addresses.");
            }
            emails.add(address);
        }
        if (emails.size() > 5) {
            throw bad("emailTo", "Enter at most 5 email addresses.");
        }
        Set<String> numbers = new LinkedHashSet<>();
        for (String m : r.whatsappTo() == null ? List.<String>of() : r.whatsappTo()) {
            String digits = m == null ? "" : m.trim();
            if (!MOBILE.matcher(digits).matches()) {
                throw bad("whatsappTo", "Enter 10-digit mobile numbers starting with 6 to 9.");
            }
            numbers.add("+91" + digits);
        }
        if (numbers.size() > 5) {
            throw bad("whatsappTo", "Enter at most 5 numbers.");
        }
        if (enabled && !((viaEmail && !emails.isEmpty()) || (viaWhatsapp && !numbers.isEmpty()))) {
            throw bad(viaWhatsapp && !viaEmail ? "whatsappTo" : "emailTo", "Add at least one address or number to send to, or switch the digest off.");
        }
        UUID by = TenantContext.userId().orElseThrow();
        Instant now = clock.instant();
        boolean ok = Boolean.TRUE.equals(tx.execute(s -> {
            var existing = store.find(tenantId);
            boolean done;
            if (existing.isEmpty()) {
                store.insert(tenantId, enabled, hour, json.writeValueAsString(sections), viaEmail, json.writeValueAsString(emails), viaWhatsapp, json.writeValueAsString(numbers), by, now);
                done = true;
            } else {
                done = version != null && store.update(tenantId, version, enabled, hour, json.writeValueAsString(sections), viaEmail, json.writeValueAsString(emails), viaWhatsapp, json.writeValueAsString(numbers), by, now);
            }
            if (done) {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.OWNER_DIGEST, "digest", (enabled ? "Set up the owner digest at " + hour + ":00" : "Switched the owner digest off"))
                        .after(Map.of("enabled", enabled, "sendHour", hour, "sections", sections, "emails", emails.size(), "numbers", numbers.size())));
            }
            return done;
        }));
        if (!ok) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return view(store.find(tenantId).orElseThrow());
    }

    // ---------------------------------------------------------------- composing and sending

    /** Today's digest as the signed-in person sees it, for the chosen sections (the saved ones when none are given). */
    public Preview preview() {
        permissions.require(VIEW);
        Setting s = store.find(TenantContext.requireTenantId()).orElse(null);
        return compose(s == null ? store.sections().stream().map(OwnerDigestStore.Section::code).toList() : read(s.sections()));
    }

    /** Sends today's digest now to the saved recipients; each send is logged. Needs the setting to be saved with a channel. */
    public SendResult sendNow() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Setting s = store.find(tenantId).orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT, "DIGEST_NOT_SET_UP", "Save the digest settings first."));
        List<RunView> runs = deliver(tenantId, s, "MANUAL");
        audit(runs, "Sent the owner digest now");
        return result(runs);
    }

    /** One scheduled send for a business, as the person who saved the setting; never throws. */
    void runScheduled(UUID tenantId) {
        try {
            Setting s = store.find(tenantId).orElse(null);
            LocalDate today = LocalDate.now(clock.withZone(INDIA));
            if (s == null || !s.enabled() || !Boolean.TRUE.equals(tx.execute(st -> store.claim(tenantId, today)))) {
                return;
            }
            if (!permissions.has(VIEW)) {
                tx.executeWithoutResult(st -> {
                    store.insertRun(tenantId, UUID.randomUUID(), today, "SCHEDULED", "EMAIL", "-", "SKIPPED", "The person who set this up is no longer active, so the digest was switched off.", clock.instant());
                    store.disable(tenantId);
                });
                return;
            }
            audit(deliver(tenantId, s, "SCHEDULED"), "Sent the daily owner digest");
        } catch (RuntimeException e) {
            log.error("owner digest failed for tenant {}", tenantId, e);
        }
    }

    private List<RunView> deliver(UUID tenantId, Setting s, String trigger) {
        Preview p = compose(read(s.sections()));
        LocalDate day = p.day();
        List<RunView> runs = new ArrayList<>();
        if (s.viaEmail()) {
            for (String to : read(s.emailTo())) {
                String status = "SENT";
                String message = null;
                if (!email.enabled()) {
                    status = "FAILED";
                    message = "Email is not set up for this system.";
                } else {
                    try {
                        email.send(new EmailSender.OutgoingEmail(to, p.subject(), p.text())
                                .using("OWNER_DIGEST", EmailSender.values("date", DAY.format(day), "figures", figures(p.lines()))));
                    } catch (RuntimeException e) {
                        status = "FAILED";
                        message = "The email could not be sent.";
                    }
                }
                runs.add(record(tenantId, day, trigger, "EMAIL", maskEmail(to), status, message));
            }
        }
        if (s.viaWhatsapp()) {
            List<String> params = new ArrayList<>();
            params.add(DAY.format(day));
            p.lines().forEach(l -> params.add(l.available() ? l.value() : "n/a"));
            for (String to : read(s.whatsappTo())) {
                String status = "SENT";
                String message = null;
                if (!whatsapp.enabled()) {
                    status = "FAILED";
                    message = "WhatsApp is not switched on for this system.";
                } else {
                    try {
                        whatsapp.send(new WhatsAppSender.OutgoingWhatsApp(to, properties.whatsappTemplate(), params, p.text()));
                    } catch (RuntimeException e) {
                        status = "FAILED";
                        message = "The WhatsApp message could not be sent.";
                    }
                }
                runs.add(record(tenantId, day, trigger, "WHATSAPP", "******" + to.substring(to.length() - 4), status, message));
            }
        }
        return runs;
    }

    private RunView record(UUID tenantId, LocalDate day, String trigger, String channel, String to, String status, String message) {
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        tx.executeWithoutResult(st -> store.insertRun(tenantId, id, day, trigger, channel, to, status, message, now));
        return new RunView(id.toString(), day, trigger, channel, to, status, message, now);
    }

    private void audit(List<RunView> runs, String summary) {
        long sent = runs.stream().filter(r -> r.status().equals("SENT")).count();
        tx.executeWithoutResult(st -> audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.OWNER_DIGEST, "digest", summary + " (" + sent + " of " + runs.size() + " sent)")));
    }

    private static SendResult result(List<RunView> runs) {
        return new SendResult((int) runs.stream().filter(r -> r.status().equals("SENT")).count(), (int) runs.stream().filter(r -> r.status().equals("FAILED")).count(), runs);
    }

    public RunPage runs(Integer page, Integer size) {
        permissions.require(VIEW);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, 100);
        int pg = page == null || page < 0 ? 0 : page;
        var result = store.runs(TenantContext.requireTenantId(), pg * sz, sz);
        return new RunPage(result.rows().stream().map(r -> new RunView(r.id().toString(), r.day(), r.trigger(), r.channel(), r.toMasked(), r.status(), r.message(), r.at())).toList(), pg, sz, result.total(), (int) ((result.total() + sz - 1) / sz));
    }

    // ---------------------------------------------------------------- the figures

    private Preview compose(List<String> sections) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        var home = dashboard.get();
        Map<String, HomeDashboardService.Widget> widgets = new java.util.HashMap<>();
        home.widgets().forEach(w -> widgets.put(w.code(), w));
        String cur = properties.currencyLabel();
        List<Line> lines = new ArrayList<>();
        Map<String, String> labels = new java.util.HashMap<>();
        store.sections().forEach(s -> labels.put(s.code(), s.label()));
        for (String code : sections) {
            String label = labels.getOrDefault(code, code);
            lines.add(switch (code) {
                case "SALES" -> money(code, label, widgets.get("TODAY_SALES"), cur, widgets.get("INVOICES"));
                case "COLLECTIONS" -> money(code, label, widgets.get("CASH_COLLECTION"), cur, null);
                case "PURCHASES" -> money(code, label, widgets.get("TODAY_PURCHASES"), cur, null);
                case "LOW_STOCK" -> count(code, label, widgets.get("LOW_STOCK"), "medicines at or below their reorder level");
                case "NEAR_EXPIRY" -> count(code, label, widgets.get("NEAR_EXPIRY"), "batches near expiry");
                case "CASH" -> cash(code, label, tenantId, today, cur);
                case "OVERDUE" -> overdue(code, label, today, cur);
                case "EXCEPTIONS" -> exceptions(code, label, today);
                default -> new Line(code, label, null, "This section has no data source.", false);
            });
        }
        StringBuilder text = new StringBuilder("Your day on " + DAY.format(today) + "\n\n");
        text.append(figures(lines)).append("\n\nSent automatically by Marunthagam.");
        return new Preview(today, "Daily digest: " + DAY.format(today), lines, text.toString());
    }

    private static String figures(List<Line> lines) {
        return lines.stream().map(l -> l.label() + ": " + (l.available() ? l.value() + (l.note() == null ? "" : " (" + l.note() + ")")
                : "not available (" + l.note() + ")")).collect(java.util.stream.Collectors.joining("\n"));
    }

    private static Line money(String code, String label, HomeDashboardService.Widget w, String cur, HomeDashboardService.Widget count) {
        if (w == null) {
            return new Line(code, label, null, "you may not see this figure", false);
        }
        if (!HomeDashboardService.READY.equals(w.status())) {
            return new Line(code, label, null, w.reason(), false);
        }
        String note = count != null && HomeDashboardService.READY.equals(count.status()) ? count.value() + " bills" : null;
        return new Line(code, label, cur + " " + w.value(), note, true);
    }

    private static Line count(String code, String label, HomeDashboardService.Widget w, String what) {
        if (w == null) {
            return new Line(code, label, null, "you may not see this figure", false);
        }
        if (!HomeDashboardService.READY.equals(w.status())) {
            return new Line(code, label, null, w.reason(), false);
        }
        return new Line(code, label, w.value(), what, true);
    }

    private Line cash(String code, String label, UUID tenantId, LocalDate today, String cur) {
        if (!permissions.has("accounting.books.view")) {
            return new Line(code, label, null, "you may not see the books", false);
        }
        CashPosition.Balances b = tx.execute(st -> cash.balances(tenantId, today));
        return new Line(code, label, cur + " " + two(b.cash()), "bank " + cur + " " + two(b.bank()), true);
    }

    private Line overdue(String code, String label, LocalDate today, String cur) {
        try {
            var b = balances.receivables(null, today, true, 0, 1);
            return new Line(code, label, cur + " " + b.overdue(), b.parties() + " customers", true);
        } catch (MarunthagamException e) {
            return new Line(code, label, null, "you may not see what customers owe", false);
        }
    }

    private Line exceptions(String code, String label, LocalDate today) {
        try {
            long n = exceptions.list(null, null, today, today, 0, 1).totalItems();
            return new Line(code, label, String.valueOf(n), "cancelled, back-dated, reprinted and other unusual bills today", true);
        } catch (MarunthagamException e) {
            return new Line(code, label, null, "you may not see the exceptions", false);
        }
    }

    // ---------------------------------------------------------------- helpers

    private Settings view(Setting s) {
        List<SectionOption> options = store.sections().stream().map(o -> new SectionOption(o.code(), o.label())).toList();
        boolean canManage = permissions.has(MANAGE);
        if (s == null) {
            return new Settings(false, 20, options.stream().map(SectionOption::code).toList(), true, List.of(), false, List.of(), false, null, null, options, email.enabled(), whatsapp.enabled(), canManage);
        }
        return new Settings(s.enabled(), s.sendHour(), read(s.sections()), s.viaEmail(), read(s.emailTo()), s.viaWhatsapp(), read(s.whatsappTo()).stream().map(n -> n.substring(3)).toList(), true, s.version(), s.lastSentFor(), options,
                email.enabled(), whatsapp.enabled(), canManage);
    }

    private List<String> read(String text) {
        return json.readValue(text, LIST);
    }

    private static String two(BigDecimal v) {
        return v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static String maskEmail(String to) {
        int at = to.indexOf('@');
        return at <= 1 ? to : to.charAt(0) + "***" + to.substring(at);
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "OWNER_DIGEST_INVALID", message).setProperty("field", field);
    }

    /** The businesses due for their digest now (across tenants, call as the system). */
    List<OwnerDigestStore.Due> due() {
        Instant now = clock.instant();
        return store.due(LocalDate.ofInstant(now, INDIA), now.atZone(INDIA).getHour(), properties.perPass());
    }

    List<String> rolesOf(UUID tenantId, UUID userId) {
        return people.rolesOfActiveUser(tenantId, userId);
    }
}

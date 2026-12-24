package com.setupsworks.marunthagam.modules.notification.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.BusinessName;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.notification.api.ReadyTemplates;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender.OutgoingWhatsApp;
import com.setupsworks.marunthagam.modules.notification.repository.WhatsAppUsageStore;
import com.setupsworks.marunthagam.modules.notification.repository.WhatsAppUsageStore.LibraryEntry;
import com.setupsworks.marunthagam.modules.notification.repository.WhatsAppUsageStore.Cap;
import com.setupsworks.marunthagam.modules.notification.repository.WhatsAppUsageStore.Template;
import com.setupsworks.marunthagam.modules.notification.repository.WhatsAppUsageStore.Total;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * WhatsApp usage and cost (/admin/integrations/whatsapp/usage, NTF-08). Every message the system sends is recorded with its Meta category (from the business's template list, else
 * {@code meno.whatsapp.default-category}) and its cost at the per-message rate the business entered for that category (none entered: cost 0 and the page says so; the published India rates disagree between
 * sources). A monthly cap on messages and/or cost refuses further messages once reached (recorded as BLOCKED, visible on the page) and the owner is told once when usage reaches the alert percent and once at the
 * cap. Months are India calendar months. Needs notification.whatsapp.view to see and .manage to change templates, rates and the cap.
 */
@Service
public class WhatsAppUsageService implements ReadyTemplates {

    public static final String VIEW = "notification.whatsapp.view";
    public static final String MANAGE = "notification.whatsapp.manage";
    static final Set<String> CATEGORIES = Set.of("UTILITY", "MARKETING", "AUTHENTICATION", "SERVICE");
    static final Set<String> STATUSES = Set.of("DRAFT", "PENDING", "APPROVED", "REJECTED", "PAUSED");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern NAME = Pattern.compile("^[a-z0-9_]{1,80}$");
    private static final Pattern LANGUAGE = Pattern.compile("^[a-z]{2}(_[A-Z]{2})?$");
    private static final Pattern DECIMAL = Pattern.compile("^\\d{1,9}(\\.\\d{1,4})?$");

    @Schema(name = "WhatsAppOption")
    public record Option(String code, String label) {
    }

    @Schema(name = "WhatsAppUsageTotal")
    public record TotalView(String key, String label, long messages, long sent, String cost) {
    }

    @Schema(name = "WhatsAppCap")
    public record CapView(int monthlyMessages, String monthlyCost, int alertPercent, Long version) {
    }

    @Schema(name = "WhatsAppCapState")
    public record CapState(CapView cap, long usedMessages, String usedCost, int percentUsed, String state) {
    }

    @Schema(name = "WhatsAppRate")
    public record RateView(String category, LocalDate effectiveFrom, String rate) {
    }

    @Schema(name = "WhatsAppUsageSummary")
    public record Summary(String month, boolean providerOn, long messages, long sent, long failed, long blocked, String cost, boolean ratesMissing, List<TotalView> byCategory, List<TotalView> byBranch, List<TotalView> byTemplate,
            CapState cap, List<Option> categories, List<Option> statuses, boolean canManage) {
    }

    @Schema(name = "WhatsAppTemplate")
    public record TemplateView(String id, String name, String language, String category, String status, String rejectionReason, Instant updatedAt, long version, String body) {
    }

    @Schema(name = "WhatsAppLibraryTemplate")
    public record LibraryView(String code, String area, String usedFor, String name, String category, String body, String values, String usedOn, boolean automatic, boolean cloudReady, boolean added) {
    }

    @Schema(name = "WhatsAppLibraryAddRequest")
    public record LibraryAddRequest(String code) {
    }

    @Schema(name = "WhatsAppTemplateRequest")
    public record TemplateRequest(UUID id, String name, String language, String category, String status, String rejectionReason, String body) {
    }

    @Schema(name = "WhatsAppRateRequest")
    public record RateRequest(String category, String rate, LocalDate effectiveFrom) {
    }

    @Schema(name = "WhatsAppCapRequest")
    public record CapRequest(Integer monthlyMessages, String monthlyCost, Integer alertPercent) {
    }

    @Schema(name = "WhatsAppMessage")
    public record MessageView(String id, String branch, String template, String category, String to, String status, String reason, String cost, Instant sentAt) {
    }

    @Schema(name = "WhatsAppMessagePage")
    public record MessagePage(List<MessageView> items, int page, int size, long totalItems, int totalPages) {
    }

    /** What the sender should do with one message. */
    public record Decision(boolean allowed, String category, BigDecimal cost) {
    }

    private final WhatsAppUsageStore store;
    private final WhatsAppProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AlertRecipients recipients;
    private final InAppNotifier notifier;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final BusinessName businessName;

    WhatsAppUsageService(WhatsAppUsageStore store, WhatsAppProperties properties, PermissionChecker permissions, AuditRecorder audit, AlertRecipients recipients, InAppNotifier notifier, Clock clock,
            PlatformTransactionManager transactionManager, BusinessName businessName) {
        this.businessName = businessName;
        this.store = store;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.recipients = recipients;
        this.notifier = notifier;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ---------------------------------------------------------------- the sender's side

    /** Decides one message before it goes: its category and cost, or refuses it (and records the refusal) when the month's cap is reached. Without a business in context it does nothing. */
    public Decision admit(OutgoingWhatsApp m) {
        UUID tenantId = TenantContext.tenantId().orElse(null);
        if (tenantId == null) {
            return new Decision(true, properties.defaultCategory(), BigDecimal.ZERO);
        }
        Instant now = clock.instant();
        String category = store.categoryOf(tenantId, m.template()).orElse(properties.defaultCategory());
        BigDecimal cost = store.rateOn(tenantId, category, LocalDate.ofInstant(now, INDIA)).orElse(BigDecimal.ZERO);
        Cap cap = store.cap(tenantId).orElse(null);
        if (cap != null) {
            var used = store.used(tenantId, monthStart(now), monthStart(now).atZone(INDIA).plusMonths(1).toInstant());
            boolean messagesFull = cap.monthlyMessages() > 0 && used.messages() >= cap.monthlyMessages();
            boolean costFull = cap.monthlyCost().signum() > 0 && used.cost().compareTo(cap.monthlyCost()) >= 0;
            if (messagesFull || costFull) {
                store.insertMessage(tenantId, UUID.randomUUID(), m.branchId(), m.template(), category, masked(m.to()), "BLOCKED", "The monthly WhatsApp cap was reached.", BigDecimal.ZERO, now);
                return new Decision(false, category, BigDecimal.ZERO);
            }
        }
        return new Decision(true, category, cost);
    }

    /** Messages that went today (India). */
    long sentToday(UUID tenantId) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), INDIA);
        return store.used(tenantId, today.atStartOfDay(INDIA).toInstant(), today.plusDays(1).atStartOfDay(INDIA).toInstant()).messages();
    }

    /** The business's own text, else the ready-made wording, so no message needs setting up first. */
    Optional<String> templateBody(UUID tenantId, String name) {
        return tx.execute(s -> store.bodyOf(tenantId, name)
                .or(() -> library(tenantId).stream().filter(e -> e.name().equals(name)).map(LibraryEntry::body).findFirst()));
    }

    /** The ready-made list, signed with this business's name. */
    private List<LibraryEntry> library(UUID tenantId) {
        String shop = businessName.of(tenantId).orElse("our shop");
        return store.library().stream().map(e -> new LibraryEntry(e.code(), e.area(), e.usedFor(), e.name(), e.category(),
                e.body().replace("{{shop}}", shop), e.values(), e.usedOn(), e.automatic(), e.cloudReady())).toList();
    }

    /** A message refused by a limit other than the monthly cap. */
    void blocked(OutgoingWhatsApp m, Decision d, String reason) {
        UUID tenantId = TenantContext.requireTenantId();
        store.insertMessage(tenantId, UUID.randomUUID(), m.branchId(), m.template(), d.category(), masked(m.to()), "BLOCKED", reason, BigDecimal.ZERO, clock.instant());
    }

    /** Records the message that went (or failed) and tells the owner when usage crosses the alert percent or the cap. */
    public void record(OutgoingWhatsApp m, Decision d, boolean sent, String reason) {
        UUID tenantId = TenantContext.tenantId().orElse(null);
        if (tenantId == null) {
            return;
        }
        Instant now = clock.instant();
        store.insertMessage(tenantId, UUID.randomUUID(), m.branchId(), m.template(), d.category(), masked(m.to()), sent ? "SENT" : "FAILED", reason == null ? null : reason.substring(0, Math.min(reason.length(), 200)), sent ? d.cost() : BigDecimal.ZERO, now);
        if (sent) {
            alertIfNeeded(tenantId, now);
        }
    }

    private void alertIfNeeded(UUID tenantId, Instant now) {
        Cap cap = store.cap(tenantId).orElse(null);
        if (cap == null || (cap.monthlyMessages() == 0 && cap.monthlyCost().signum() == 0)) {
            return;
        }
        var used = store.used(tenantId, monthStart(now), monthStart(now).atZone(INDIA).plusMonths(1).toInstant());
        int pct = percent(cap, used.messages(), used.cost());
        String level = pct >= 100 ? "LIMIT" : pct >= cap.alertPercent() ? "ALERT" : null;
        if (level == null) {
            return;
        }
        LocalDate month = YearMonth.from(now.atZone(INDIA)).atDay(1);
        tx.executeWithoutResult(status -> {
            if (store.firstAlert(tenantId, month, level, now)) {
                String title = level.equals("LIMIT") ? "WhatsApp monthly cap reached" : "WhatsApp usage at " + pct + "% of the monthly cap";
                String body = level.equals("LIMIT") ? "No more WhatsApp messages are sent this month. Raise the cap on the usage page if you want them to go on." : "Check the usage page before the cap stops the messages.";
                for (UUID owner : recipients.holdersOf(tenantId, VIEW)) {
                    notifier.notify(owner, new InAppNotifier.Notice("WHATSAPP_CAP", level.equals("LIMIT") ? InAppNotifier.Severity.CRITICAL : InAppNotifier.Severity.WARNING, title, body, "/admin/integrations/whatsapp/usage"));
                }
            }
        });
    }

    private static int percent(Cap cap, long messages, BigDecimal cost) {
        int a = cap.monthlyMessages() > 0 ? (int) Math.min(1000, messages * 100 / cap.monthlyMessages()) : 0;
        int b = cap.monthlyCost().signum() > 0 ? cost.multiply(BigDecimal.valueOf(100)).divide(cap.monthlyCost(), 0, RoundingMode.DOWN).min(BigDecimal.valueOf(1000)).intValue() : 0;
        return Math.max(a, b);
    }

    // ---------------------------------------------------------------- the page

    public Summary summary(String month) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        YearMonth ym = month(month);
        Instant from = ym.atDay(1).atStartOfDay(INDIA).toInstant();
        Instant to = ym.plusMonths(1).atDay(1).atStartOfDay(INDIA).toInstant();
        List<Total> cats = store.byCategory(tenantId, from, to);
        long all = cats.stream().mapToLong(Total::messages).sum();
        long sent = cats.stream().mapToLong(Total::sent).sum();
        BigDecimal cost = cats.stream().map(Total::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
        var page = store.messages(tenantId, from, to, "FAILED", 0, 1);
        long failed = page.total();
        long blocked = store.messages(tenantId, from, to, "BLOCKED", 0, 1).total();
        var rates = store.rates(tenantId);
        boolean paidWithoutRate = cats.stream().anyMatch(c -> c.sent() > 0 && !c.key().equals("SERVICE") && rates.stream().noneMatch(r -> r.category().equals(c.key())));
        Instant now = clock.instant();
        var usedNow = store.used(tenantId, monthStart(now), monthStart(now).atZone(INDIA).plusMonths(1).toInstant());
        Cap cap = store.cap(tenantId).orElse(null);
        CapView capView = cap == null ? new CapView(0, "0.00", 80, null) : new CapView(cap.monthlyMessages(), two(cap.monthlyCost()), cap.alertPercent(), cap.version());
        int pct = cap == null ? 0 : percent(cap, usedNow.messages(), usedNow.cost());
        boolean capped = cap != null && (cap.monthlyMessages() > 0 || cap.monthlyCost().signum() > 0);
        String state = !capped ? "NONE" : pct >= 100 ? "LIMIT" : pct >= cap.alertPercent() ? "ALERT" : "OK";
        return new Summary(ym.toString(), properties.provider() != null && !properties.provider().trim().equalsIgnoreCase("none"), all, sent, failed, blocked, two(cost), paidWithoutRate,
                cats.stream().map(WhatsAppUsageService::view).toList(), store.byBranch(tenantId, from, to).stream().map(t -> new TotalView(t.key(), t.label().isEmpty() ? "No branch" : t.label(), t.messages(), t.sent(), two(t.cost()))).toList(),
                store.byTemplate(tenantId, from, to).stream().map(WhatsAppUsageService::view).toList(), new CapState(capView, usedNow.messages(), two(usedNow.cost()), pct, state),
                CATEGORIES.stream().sorted().map(c -> new Option(c, label(c))).toList(), STATUSES.stream().sorted().map(s -> new Option(s, label(s))).toList(), permissions.has(MANAGE));
    }

    public MessagePage messages(String month, String status, Integer page, Integer size) {
        permissions.require(VIEW);
        YearMonth ym = month(month);
        if (status != null && !status.isBlank() && !Set.of("SENT", "FAILED", "BLOCKED").contains(status)) {
            throw bad("status", "Choose a status from the list.");
        }
        int sz = size == null || size < 1 ? 25 : Math.min(size, 100);
        int pg = page == null || page < 0 ? 0 : page;
        var result = store.messages(TenantContext.requireTenantId(), ym.atDay(1).atStartOfDay(INDIA).toInstant(), ym.plusMonths(1).atDay(1).atStartOfDay(INDIA).toInstant(), status == null || status.isBlank() ? null : status, pg * sz, sz);
        return new MessagePage(result.rows().stream().map(m -> new MessageView(m.id().toString(), m.branchName() == null ? "No branch" : m.branchName(), m.template(), m.category(), m.toMasked(), m.status(), m.reason(), two(m.cost()), m.sentAt())).toList(),
                pg, sz, result.total(), (int) ((result.total() + sz - 1) / sz));
    }

    // ---------------------------------------------------------------- templates

    public List<TemplateView> templates() {
        permissions.require(VIEW);
        return store.templates(TenantContext.requireTenantId()).stream().map(WhatsAppUsageService::view).toList();
    }

    public TemplateView createTemplate(TemplateRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (r == null || r.id() == null) {
            throw bad("id", "Reload the page and try again.");
        }
        var existing = store.template(tenantId, r.id());
        if (existing.isPresent()) {
            return view(existing.get());
        }
        Checked c = check(r);
        UUID by = TenantContext.userId().orElse(null);
        boolean ok = Boolean.TRUE.equals(tx.execute(s -> {
            boolean inserted = store.insertTemplate(tenantId, r.id(), c.name(), c.language(), c.category(), c.status(), c.reason(), c.body(), by, clock.instant());
            if (inserted) {
                audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.WHATSAPP_USAGE, r.id(), "Added the WhatsApp template " + c.name() + " (" + c.status().toLowerCase(java.util.Locale.ROOT) + ")"));
            }
            return inserted;
        }));
        if (!ok) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "WHATSAPP_TEMPLATE_EXISTS", "This template name and language is already on the list.").setProperty("field", "name");
        }
        return view(store.template(tenantId, r.id()).orElseThrow());
    }

    /** The name and language never change (they are the template's identity at Meta); category, status and the refusal reason do. */
    public TemplateView updateTemplate(UUID id, long version, TemplateRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Template current = store.template(tenantId, id).orElseThrow(() -> notFound());
        Checked c = check(new TemplateRequest(id, current.name(), current.language(), r.category(), r.status(), r.rejectionReason(), r.body()));
        boolean ok = Boolean.TRUE.equals(tx.execute(s -> {
            boolean moved = store.updateTemplate(tenantId, id, version, c.category(), c.status(), c.reason(), c.body(), clock.instant(), TenantContext.userId().orElse(null));
            if (moved) {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.WHATSAPP_USAGE, id, "WhatsApp template " + c.name() + " is now " + c.status().toLowerCase(java.util.Locale.ROOT))
                        .before(Map.of("status", current.status(), "category", current.category())).after(Map.of("status", c.status(), "category", c.category())));
            }
            return moved;
        }));
        if (!ok) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return view(store.template(tenantId, id).orElseThrow());
    }

    public void deleteTemplate(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Template current = store.template(tenantId, id).orElseThrow(() -> notFound());
        tx.executeWithoutResult(s -> {
            store.deleteTemplate(tenantId, id);
            audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.WHATSAPP_USAGE, id, "Removed the WhatsApp template " + current.name()));
        });
    }

    // ---------------------------------------------------------------- the ready-made library

    public List<LibraryView> library() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        // In one transaction, so row-level security sees the business.
        return tx.execute(s -> {
            List<Template> own = store.templates(tenantId);
            return library(tenantId).stream().map(e -> {
                var mine = own.stream().filter(t -> t.name().equals(e.name())).toList();
                return new LibraryView(e.code(), e.area(), e.usedFor(), e.name(), e.category(), e.body(), e.values(), e.usedOn(), e.automatic(), e.cloudReady(), !mine.isEmpty() && mine.stream().anyMatch(t -> t.body() != null));
            }).toList();
        });
    }

    /**
     * Copies library wording into the business's own list: one message, or all that are missing when {@code code} is null.
     * Adding again changes nothing. A linked phone needs no approval, so there it is ready at once; for the Cloud API it
     * starts as a draft until Meta has approved it.
     */
    public List<LibraryView> addFromLibrary(LibraryAddRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String code = r == null || r.code() == null || r.code().isBlank() ? null : r.code();
        UUID by = TenantContext.userId().orElse(null);
        tx.executeWithoutResult(s -> {
            boolean linked = store.sendsByLinkedPhone(tenantId);
            var chosen = library(tenantId).stream().filter(e -> code == null ? linked || e.cloudReady() : e.code().equals(code)).toList();
            if (chosen.isEmpty()) {
                throw bad("code", "Choose a message from the library.");
            }
            for (LibraryEntry e : chosen) {
                if (!linked && !e.cloudReady()) {
                    throw bad("code", "This wording works on a linked phone only. Write your own template for the Cloud API.");
                }
                Instant now = clock.instant();
                boolean listed = store.templates(tenantId).stream().anyMatch(t -> t.name().equals(e.name()));
                boolean changed = listed ? store.fillBody(tenantId, e.name(), e.body(), now, by)
                        : store.insertTemplate(tenantId, UUID.randomUUID(), e.name(), "en", e.category(), linked ? "APPROVED" : "DRAFT", null, e.body(), by, now);
                if (changed) {
                    audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.WHATSAPP_USAGE, e.name(), "Added the WhatsApp template " + e.name() + " from the library"));
                }
            }
        });
        return library();
    }

    @Override
    public boolean ready(String name) {
        UUID tenantId = TenantContext.requireTenantId();
        return Boolean.TRUE.equals(tx.execute(s -> {
            var listed = store.templates(tenantId).stream().filter(t -> t.name().equals(name)).toList();
            if (!listed.isEmpty()) {
                return listed.stream().anyMatch(t -> t.status().equals("APPROVED"));
            }
            var ready = library(tenantId).stream().filter(e -> e.name().equals(name)).findFirst();
            if (ready.isEmpty() || !store.sendsByLinkedPhone(tenantId)) {
                return false;
            }
            LibraryEntry e = ready.get();
            if (store.insertTemplate(tenantId, UUID.randomUUID(), name, "en", e.category(), "APPROVED", null, e.body(),
                    TenantContext.userId().orElse(null), clock.instant())) {
                audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.WHATSAPP_USAGE, name, "Added the WhatsApp template " + name + " from the library"));
            }
            return true;
        }));
    }

    // ---------------------------------------------------------------- rates and cap

    public List<RateView> rates() {
        permissions.require(VIEW);
        return store.rates(TenantContext.requireTenantId()).stream().map(r -> new RateView(r.category(), r.effectiveFrom(), r.rate().setScale(4, RoundingMode.HALF_UP).toPlainString())).toList();
    }

    public List<RateView> putRate(RateRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String category = r == null || r.category() == null ? "" : r.category();
        if (!CATEGORIES.contains(category)) {
            throw bad("category", "Choose a category from the list.");
        }
        if (r.rate() == null || !DECIMAL.matcher(r.rate().trim()).matches() || new BigDecimal(r.rate().trim()).compareTo(BigDecimal.valueOf(1000)) > 0) {
            throw bad("rate", "Enter the rate per message, up to 4 decimals and at most 1000.");
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), INDIA);
        LocalDate from = r.effectiveFrom() == null ? today : r.effectiveFrom();
        if (from.isBefore(today.minusYears(2)) || from.isAfter(today.plusDays(31))) {
            throw bad("effectiveFrom", "Choose a date from the last two years up to a month ahead.");
        }
        BigDecimal rate = new BigDecimal(r.rate().trim());
        tx.executeWithoutResult(s -> {
            store.putRate(tenantId, category, from, rate, TenantContext.userId().orElse(null), clock.instant());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.WHATSAPP_USAGE, category, "Set the WhatsApp " + category.toLowerCase(java.util.Locale.ROOT) + " rate to " + rate.setScale(4, RoundingMode.HALF_UP).toPlainString() + " from " + from));
        });
        return rates();
    }

    public CapState putCap(Long version, CapRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        int messages = r == null || r.monthlyMessages() == null ? 0 : r.monthlyMessages();
        if (messages < 0 || messages > 10_000_000) {
            throw bad("monthlyMessages", "Enter 0 (no cap) up to 10,000,000 messages.");
        }
        String costText = r == null || r.monthlyCost() == null || r.monthlyCost().isBlank() ? "0" : r.monthlyCost().trim();
        if (!DECIMAL.matcher(costText).matches() || new BigDecimal(costText).compareTo(BigDecimal.valueOf(100_000_000)) > 0) {
            throw bad("monthlyCost", "Enter 0 (no cap) or an amount up to 100,000,000.");
        }
        int alert = r.alertPercent() == null ? 80 : r.alertPercent();
        if (alert < 1 || alert > 100) {
            throw bad("alertPercent", "Enter a percentage from 1 to 100.");
        }
        BigDecimal cost = new BigDecimal(costText).setScale(4, RoundingMode.HALF_UP);
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        boolean ok = Boolean.TRUE.equals(tx.execute(s -> {
            var existing = store.cap(tenantId);
            boolean done;
            if (existing.isEmpty()) {
                store.insertCap(tenantId, messages, cost, alert, by, now);
                done = true;
            } else {
                done = version != null && store.updateCap(tenantId, version, messages, cost, alert, by, now);
            }
            if (done) {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.WHATSAPP_USAGE, "cap", "Set the monthly WhatsApp cap: " + messages + " messages, cost " + two(cost) + ", alert at " + alert + "%"));
            }
            return done;
        }));
        if (!ok) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return summary(null).cap();
    }

    // ---------------------------------------------------------------- helpers

    private record Checked(String name, String language, String category, String status, String reason, String body) {
    }

    private Checked check(TemplateRequest r) {
        String name = r.name() == null ? "" : r.name().trim();
        if (!NAME.matcher(name).matches()) {
            throw bad("name", "Use lower-case letters, digits and underscores, up to 80 characters.");
        }
        String language = r.language() == null ? "" : r.language().trim();
        if (!LANGUAGE.matcher(language).matches()) {
            throw bad("language", "Enter a language code such as en or en_US.");
        }
        if (r.category() == null || !CATEGORIES.contains(r.category())) {
            throw bad("category", "Choose a category from the list.");
        }
        if (r.status() == null || !STATUSES.contains(r.status())) {
            throw bad("status", "Choose a status from the list.");
        }
        String reason = r.rejectionReason() == null || r.rejectionReason().isBlank() ? null : r.rejectionReason().trim();
        if (reason != null && (!r.status().equals("REJECTED") || reason.length() > 200)) {
            throw bad("rejectionReason", r.status().equals("REJECTED") ? "Use at most 200 characters." : "A reason belongs only to a rejected template.");
        }
        String body = r.body() == null || r.body().isBlank() ? null : r.body().strip();
        if (body != null && body.length() > 1024) {
            throw bad("body", "Use at most 1024 characters.");
        }
        return new Checked(name, language, r.category(), r.status(), reason, body);
    }

    private YearMonth month(String text) {
        YearMonth current = YearMonth.from(clock.instant().atZone(INDIA));
        if (text == null || text.isBlank()) {
            return current;
        }
        try {
            YearMonth ym = YearMonth.parse(text.trim());
            if (ym.isAfter(current) || ym.isBefore(current.minusYears(5))) {
                throw bad("month", "Choose a month from the last five years up to this month.");
            }
            return ym;
        } catch (DateTimeParseException e) {
            throw bad("month", "Choose a month as YYYY-MM.");
        }
    }

    private static Instant monthStart(Instant now) {
        return YearMonth.from(now.atZone(INDIA)).atDay(1).atStartOfDay(INDIA).toInstant();
    }

    private static TotalView view(Total t) {
        return new TotalView(t.key(), t.label(), t.messages(), t.sent(), two(t.cost()));
    }

    private static TemplateView view(Template t) {
        return new TemplateView(t.id().toString(), t.name(), t.language(), t.category(), t.status(), t.rejectionReason(), t.updatedAt(), t.version(), t.body());
    }

    private static String label(String code) {
        String lower = code.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static String two(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String masked(String to) {
        return to == null || to.length() < 4 ? "?" : "******" + to.substring(to.length() - 4);
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "WHATSAPP_USAGE_INVALID", message).setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "WHATSAPP_TEMPLATE_NOT_FOUND", "We couldn’t find that template.");
    }
}

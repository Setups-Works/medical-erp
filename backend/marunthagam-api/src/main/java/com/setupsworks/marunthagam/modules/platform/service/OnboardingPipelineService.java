package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender.OutgoingWhatsApp;
import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.Contact;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.Filter;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.FunnelTotals;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.Helper;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.Nudge;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.Row;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.StageTotal;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.Step;
import com.setupsworks.marunthagam.modules.platform.repository.OnboardingPipelineStore.Template;
import com.setupsworks.marunthagam.security.PlatformAccess;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The onboarding pipeline (PLT-28): where each business stands between sign-up and its first bills, how long it has not
 * moved, the days left of its trial, who helps it, and set-up reminders to its owner. Seeing it needs
 * platform.customer.view; assigning and sending need platform.onboarding.manage. Staff never see the owner's address, only
 * a masked one. Every change is a {@code platform_change} row.
 */
@Service
public class OnboardingPipelineService {

    static final String VIEW = "platform.customer.view";
    static final String MANAGE = "platform.onboarding.manage";
    static final String VERIFY = "VERIFY";
    static final String GO_LIVE = "GO_LIVE";
    static final String LIVE = "LIVE";
    static final String FIRST_BILLS = "FIRST_BILLS";
    private static final String EMAIL = "EMAIL";
    private static final String WHATSAPP = "WHATSAPP";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "OnboardingStage")
    public record Stage(String code, String label, long businesses, long stuck) {
    }

    /** {@code percent} is of the businesses that signed up in the period, rounded down. */
    @Schema(name = "OnboardingFunnelStep")
    public record FunnelStep(String code, String label, long businesses, int percent) {
    }

    @Schema(name = "OnboardingFunnel")
    public record Funnel(int days, List<Integer> windows, List<FunnelStep> steps) {
    }

    @Schema(name = "OnboardingHelper")
    public record HelperView(UUID id, String name) {
    }

    @Schema(name = "OnboardingPipelineOverview")
    public record Overview(int stuckDays, long stuck, List<Stage> stages, Funnel funnel, List<HelperView> helpers) {
    }

    /** {@code trialDaysLeft} is null when the business is not on a trial, and below 0 once the trial has ended. */
    @Schema(name = "OnboardingBusiness")
    public record Business(UUID id, String name, String code, Instant createdAt, String stage, String stageLabel,
            long daysInStage, boolean stuck, long stepsDone, long stepsTotal, long bills, String planName,
            Integer trialDaysLeft, Instant lastActivityAt, UUID helperId, String helperName, Instant lastNudgeAt,
            long version) {
    }

    @Schema(name = "OnboardingBusinessPage")
    public record BusinessPage(List<Business> items, int page, int size, long totalItems, int totalPages) {
    }

    /** A message as the owner will read it. */
    @Schema(name = "OnboardingNudgePreview")
    public record Preview(String template, String label, String subject, String body) {
    }

    /** {@code unavailable} says why this channel can't be used; null when it can. */
    @Schema(name = "OnboardingNudgeChannel")
    public record Channel(String code, String label, String sendsTo, String unavailable) {
    }

    @Schema(name = "OnboardingNudge")
    public record NudgeView(UUID id, String templateLabel, String channel, String sentTo, String sentBy, Instant sentAt) {
    }

    /** {@code nextAllowedAt} is null when a message can go now. */
    @Schema(name = "OnboardingNudges")
    public record Nudges(List<Preview> templates, List<Channel> channels, Instant nextAllowedAt, List<NudgeView> history) {
    }

    private final OnboardingPipelineStore store;
    private final OnboardingPipelineProperties props;
    private final PlatformAccess access;
    private final PlatformChangeLog changes;
    private final EmailSender emails;
    private final WhatsAppSender whatsApp;
    private final Clock clock;

    OnboardingPipelineService(OnboardingPipelineStore store, OnboardingPipelineProperties props, PlatformAccess access,
            PlatformChangeLog changes, EmailSender emails, WhatsAppSender whatsApp, Clock clock) {
        this.store = store;
        this.props = props;
        this.access = access;
        this.changes = changes;
        this.emails = emails;
        this.whatsApp = whatsApp;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Overview overview(Integer days) {
        access.require(VIEW);
        int window = days == null ? props.windows().getFirst() : days;
        if (!props.windows().contains(window)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_ONBOARDING_PERIOD_INVALID",
                    "Choose one of the periods offered.");
        }
        Instant now = clock.instant();
        Map<String, StageTotal> totals = store.stages(props.firstBills(), stuckBefore(now)).stream()
                .collect(Collectors.toMap(StageTotal::stage, Function.identity()));
        List<Stage> stages = labels().entrySet().stream().map(e -> {
            StageTotal t = totals.get(e.getKey());
            return new Stage(e.getKey(), e.getValue(), t == null ? 0 : t.businesses(), t == null ? 0 : t.stuck());
        }).toList();
        FunnelTotals f = store.funnel(props.firstBills(), now.minus(Duration.ofDays(window)));
        List<FunnelStep> steps = List.of(
                step("SIGNED_UP", "Signed up", f.signedUp(), f.signedUp()),
                step("VERIFIED", "Verified", f.verified(), f.signedUp()),
                step(LIVE, "Went live", f.live(), f.signedUp()),
                step(FIRST_BILLS, "First " + props.firstBills() + " bills", f.firstBills(), f.signedUp()));
        return new Overview(props.stuckDays(), stages.stream().mapToLong(Stage::stuck).sum(), stages,
                new Funnel(window, props.windows().stream().sorted().toList(), steps),
                store.helpers().stream().map(h -> new HelperView(h.id(), h.name())).toList());
    }

    private static FunnelStep step(String code, String label, long n, long of) {
        return new FunnelStep(code, label, n, of == 0 ? 0 : (int) (n * 100 / of));
    }

    @Transactional(readOnly = true)
    public BusinessPage businesses(String q, String stage, UUID helperId, boolean unassigned, boolean stuckOnly, int page,
            int size) {
        access.require(VIEW);
        Map<String, String> labels = labels();
        String st = stage == null ? "" : stage.trim();
        if (!st.isEmpty() && !labels.containsKey(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_ONBOARDING_STAGE_INVALID", "Choose a step from the list.");
        }
        Instant now = clock.instant();
        Filter filter = new Filter(q == null ? "" : q.trim(), st, helperId, unassigned, stuckOnly, stuckBefore(now),
                props.firstBills());
        long total = store.count(filter);
        int required = store.requiredSteps().size();
        return new BusinessPage(store.page(filter, page, size).stream().map(r -> view(r, labels, required, now)).toList(),
                page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional
    public Business assignHelper(UUID tenantId, UUID helperId, long version) {
        access.require(MANAGE);
        Row row = find(tenantId);
        Helper helper = helperId == null ? null
                : store.helpers().stream().filter(h -> h.id().equals(helperId)).findFirst()
                        .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_ONBOARDING_HELPER_INVALID",
                                "Choose a helper from the list."));
        Instant now = clock.instant();
        if (!store.assign(tenantId, helperId, version, access.requireUserId(), now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        changes.record("ONBOARDING_HELPER", tenantId.toString(), summary(helper == null
                ? "Removed the set-up helper of " + row.name()
                : helper.name() + " now helps " + row.name() + " with set-up"));
        return view(find(tenantId), labels(), store.requiredSteps().size(), now);
    }

    @Transactional(readOnly = true)
    public Nudges nudges(UUID tenantId) {
        access.require(MANAGE);
        Row row = find(tenantId);
        String audience = audience(row);
        List<Preview> previews = audience == null ? List.of()
                : store.templates(audience).stream().map(t -> preview(t, row)).toList();
        Contact contact = store.contact(tenantId).orElse(new Contact(null, null));
        return new Nudges(previews, List.of(channel(EMAIL, contact), channel(WHATSAPP, contact)), nextAllowed(row),
                store.nudges(tenantId).stream().map(OnboardingPipelineService::view).toList());
    }

    /** Sends after commit. The same {@code id} again answers with the first message and sends nothing. */
    @Transactional
    public NudgeView nudge(UUID tenantId, UUID id, String templateCode, String channelCode) {
        access.require(MANAGE);
        store.lock(tenantId);
        Row row = find(tenantId);
        Nudge before = store.nudge(id).orElse(null);
        if (before != null) {
            if (!before.tenantId().equals(tenantId)) {
                throw conflict("PLATFORM_NUDGE_ID_USED", "This message was already used for another business.");
            }
            return view(before);
        }
        String audience = audience(row);
        if (audience == null) {
            throw conflict("PLATFORM_NUDGE_NOT_NEEDED", "This business has finished set-up or is suspended.");
        }
        Template template = store.templates(audience).stream().filter(t -> t.code().equals(templateCode)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_NUDGE_TEMPLATE_INVALID",
                        "This message doesn't fit where the business is now. Choose another."));
        if (!EMAIL.equals(channelCode) && !WHATSAPP.equals(channelCode)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_NUDGE_CHANNEL_INVALID", "Choose email or WhatsApp.");
        }
        if (nextAllowed(row) != null) {
            throw conflict("PLATFORM_NUDGE_TOO_SOON",
                    "This business got a message in the last " + props.nudgeGapHours() + " hours.");
        }
        Contact contact = store.contact(tenantId).orElse(new Contact(null, null));
        Channel channel = channel(channelCode, contact);
        if (channel.unavailable() == null && WHATSAPP.equals(channelCode) && template.whatsappTemplate() == null) {
            throw conflict("PLATFORM_NUDGE_CHANNEL_OFF", "This message has no WhatsApp template.");
        }
        if (channel.unavailable() != null) {
            throw conflict("PLATFORM_NUDGE_CHANNEL_OFF", channel.unavailable());
        }
        Preview text = preview(template, row);
        store.insert(id, tenantId, template.code(), channelCode, row.stage(), channel.sendsTo(), access.requireUserId(),
                clock.instant());
        changes.record("ONBOARDING_NUDGE", tenantId.toString(),
                summary("Sent \"" + template.label() + "\" by " + channel.label() + " to " + row.name()));
        if (EMAIL.equals(channelCode)) {
            afterCommit(() -> emails.send(new OutgoingEmail(contact.email(), text.subject(), text.body())
                    .using("SETUP_REMINDER", EmailSender.values("subject", text.subject(), "message", text.body()), link(row))));
        } else {
            afterCommit(() -> whatsApp.send(new OutgoingWhatsApp(contact.mobile(), template.whatsappTemplate(),
                    List.of(oneLine(row.name()), stepLabel(row), link(row)), text.subject())));
        }
        return view(store.nudge(id).orElseThrow());
    }

    // ---------------------------------------------------------------- rules

    /** Stage codes in pipeline order with their words. */
    private Map<String, String> labels() {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        m.put(VERIFY, "Verify email or mobile");
        store.requiredSteps().forEach(s -> m.put(s.code(), s.label()));
        m.put(GO_LIVE, "Go live");
        m.put(LIVE, "Live, first bills");
        m.put(FIRST_BILLS, "First " + props.firstBills() + " bills done");
        return m;
    }

    private Instant stuckBefore(Instant now) {
        return now.minus(Duration.ofDays(props.stuckDays()));
    }

    /** Which templates fit; null when there is nothing left to remind about. */
    static String audience(Row row) {
        if (!"ACTIVE".equals(row.status()) || FIRST_BILLS.equals(row.stage())) {
            return null;
        }
        return switch (row.stage()) {
            case VERIFY, GO_LIVE, LIVE -> row.stage();
            default -> "SETUP";
        };
    }

    private Business view(Row r, Map<String, String> labels, int required, Instant now) {
        boolean live = LIVE.equals(r.stage()) || FIRST_BILLS.equals(r.stage());
        Integer trialLeft = r.trial() && r.endsOn() != null
                ? (int) ChronoUnit.DAYS.between(LocalDate.ofInstant(now, INDIA), r.endsOn()) : null;
        return new Business(r.id(), r.name(), r.code(), r.createdAt(), r.stage(), labels.getOrDefault(r.stage(), r.stage()),
                Math.max(0, Duration.between(r.stageSince(), now).toDays()), !live && !r.stageSince().isAfter(stuckBefore(now)),
                r.stepsDone(), required, r.bills(), r.planName(), trialLeft, r.lastActivityAt(), r.helperId(),
                r.helperName(), r.lastNudgeAt(), r.version());
    }

    private Instant nextAllowed(Row row) {
        if (row.lastNudgeAt() == null) {
            return null;
        }
        Instant next = row.lastNudgeAt().plus(Duration.ofHours(props.nudgeGapHours()));
        return next.isAfter(clock.instant()) ? next : null;
    }

    private Channel channel(String code, Contact c) {
        if (EMAIL.equals(code)) {
            String why = !emails.enabled() ? "Email isn't set up on this server."
                    : c.email() == null ? "The owner has no email address." : null;
            return new Channel(code, "Email", maskEmail(c.email()), why);
        }
        String why = !props.whatsappEnabled() ? "WhatsApp is off: owners haven't been asked if they want it."
                : !whatsApp.enabled() ? "WhatsApp isn't set up on this server."
                : c.mobile() == null ? "The owner has no mobile number." : null;
        return new Channel(code, "WhatsApp", maskMobile(c.mobile()), why);
    }

    private Preview preview(Template t, Row row) {
        return new Preview(t.code(), t.label(), oneLine(fill(t.subject(), row)), fill(t.body(), row));
    }

    /** One pass, so a business called "{link}" stays just a name. */
    private String fill(String text, Row row) {
        Map<String, String> values = Map.of("business", oneLine(row.name()), "step", stepLabel(row), "link", link(row));
        return java.util.regex.Pattern.compile("\\{(business|step|link)}").matcher(text)
                .replaceAll(m -> java.util.regex.Matcher.quoteReplacement(values.get(m.group(1))));
    }

    private String stepLabel(Row row) {
        return labels().getOrDefault(row.stage(), "Set-up");
    }

    private String link(Row row) {
        String route = switch (row.stage()) {
            case VERIFY -> "/verify";
            case GO_LIVE -> "/onboarding/go-live";
            case LIVE -> "/dashboard";
            default -> store.requiredSteps().stream().filter(s -> s.code().equals(row.stage())).map(Step::route)
                    .findFirst().orElse("/onboarding");
        };
        return props.linkBase().replaceAll("/+$", "") + route + "/";
    }

    private Row find(UUID tenantId) {
        return store.find(tenantId, props.firstBills()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PLATFORM_TENANT_NOT_FOUND", "This business doesn't exist."));
    }

    private static NudgeView view(Nudge n) {
        return new NudgeView(n.id(), n.templateLabel(), n.channel(), n.sentTo(), n.sentBy(), n.sentAt());
    }

    /** "owner@shop.in" → "o***@shop.in". */
    static String maskEmail(String email) {
        int at = email == null ? -1 : email.indexOf('@');
        return at < 1 ? null : email.charAt(0) + "***" + email.substring(at);
    }

    static String maskMobile(String mobile) {
        return mobile == null || mobile.length() < 4 ? null : "******" + mobile.substring(mobile.length() - 4);
    }

    private static String oneLine(String s) {
        return s.replaceAll("\\p{Cntrl}+", " ").trim();
    }

    /** platform_change.summary holds 300 characters. */
    private static String summary(String s) {
        return s.length() <= 300 ? s : s.substring(0, 300);
    }

    private static MarunthagamException conflict(String code, String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, code, message);
    }

    /** A message must not go out for a change that was rolled back. */
    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}

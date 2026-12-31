package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.domain.SupportGrantee;
import com.setupsworks.marunthagam.modules.tenancy.domain.SupportScope;
import com.setupsworks.marunthagam.modules.tenancy.domain.Tenant;
import com.setupsworks.marunthagam.modules.tenancy.repository.HelpStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.HelpStore.CallRow;
import com.setupsworks.marunthagam.modules.tenancy.repository.HelpStore.EventRow;
import com.setupsworks.marunthagam.modules.tenancy.repository.HelpStore.GrantRow;
import com.setupsworks.marunthagam.modules.tenancy.repository.TenantRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Set-up help (AUT-14, /onboarding/help): the OWNER's side. A set-up call request, and the owner's time-boxed consent
 * for Marunthagam support (or the partner named by the sign-up partner code) to VIEW or ASSIST.
 *
 * <p>This side only records consent. Marunthagam support uses it through a read-only session (PLT-15,
 * {@code SupportSessionService}) that checks the grant and writes a {@code support_access_event} on every call; ASSIST is
 * read-only there too, and a PARTNER grant opens nothing yet. Staff arrange the call through {@code HelpCallService}.
 *
 * <p>Rules (mine, Prakalya / Nitheesh to confirm): one open call request and one active grant per business; a grant is
 * immutable except for ending it, revoking is final, "extend" is a new grant after the old one ended; active is always
 * {@code status = ACTIVE and expires_at > database now()}. Reads need {@code tenancy.help.view}, writes
 * {@code tenancy.help.manage} (OWNER only by default). Audit text never carries the free-text note, only its length.
 */
@Service
public class HelpService {

    public static final String VIEW = "tenancy.help.view";
    public static final String MANAGE = "tenancy.help.manage";
    static final String LANGUAGE_LIST = "support_language";

    private final HelpStore store;
    private final HelpProperties props;
    private final TenantRepository tenants;
    private final LookupLists lookups;
    private final AuditPeople people;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    HelpService(HelpStore store, HelpProperties props, TenantRepository tenants, LookupLists lookups,
            AuditPeople people, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.props = props;
        this.tenants = tenants;
        this.lookups = lookups;
        this.people = people;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ views

    @Schema(name = "HelpCallRequestView")
    public record CallRequestView(UUID id, String status, LocalDate preferredDate, String window, String windowLabel,
            String phone, String language, String note, Instant requestedAt, long version,
            @Schema(description = "Who will call; set once Marunthagam has arranged a time") String helperName, Instant scheduledAt) {
    }

    /** {@code status} is ACTIVE, REVOKED or EXPIRED as read now; {@code active} is true only for ACTIVE. */
    @Schema(name = "HelpSupportGrantView")
    public record GrantView(UUID id, String scope, String grantedToKind, String partnerCode, String status,
            boolean active, int durationHours, String note, Instant grantedAt, String grantedByName, Instant expiresAt,
            long timeLeftSeconds, Instant revokedAt, String revokedByName, long version) {
    }

    @Schema(name = "HelpSupportEventView")
    public record EventView(UUID id, UUID grantId, Instant occurredAt, String actorName, String action,
            String entityType, String entityId, String summary) {
    }

    @Schema(name = "HelpSupportEventPage")
    public record EventPage(List<EventView> items, int page, int size, long totalItems, int totalPages) {
    }

    /** {@code linked} = the partner has an active grant from the owner right now. */
    @Schema(name = "HelpPartnerView")
    public record PartnerView(String code, boolean linked) {
    }

    @Schema(name = "HelpCallWindowView")
    public record CallWindowView(String code, String label) {
    }

    @Schema(name = "HelpLanguageView")
    public record LanguageView(String code, String label) {
    }

    @Schema(name = "HelpLimitsView")
    public record LimitsView(int minHours, int defaultHours, int maxHours, int maxAdvanceDays, String timeZone,
            List<CallWindowView> callWindows, List<LanguageView> languages) {
    }

    @Schema(name = "HelpChatView")
    public record ChatView(boolean available, String url) {
    }

    @Schema(name = "HelpView")
    public record HelpView(Instant serverTime, CallRequestView callRequest, GrantView activeGrant, List<GrantView> grants,
            List<EventView> events, long eventsTotal, PartnerView partner, LimitsView limits, ChatView chat) {
    }

    public record NewCall(LocalDate preferredDate, String window, String phone, String language, String note) {
    }

    public record NewGrant(SupportScope scope, SupportGrantee grantedTo, int hours, String note) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public HelpView get() {
        permissions.require(VIEW);
        return view(TenantContext.requireTenantId());
    }

    @Transactional(readOnly = true)
    public EventPage events(int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        int pageSize = Math.min(Math.max(size, 1), props.eventsMaxPageSize());
        int pageNo = Math.max(page, 0);
        long total = store.countEvents(tenantId);
        List<EventView> items = store.events(tenantId, pageNo * pageSize, pageSize).stream().map(HelpService::event)
                .toList();
        return new EventPage(items, pageNo, pageSize, total, (int) ((total + pageSize - 1) / pageSize));
    }

    // ------------------------------------------------------------------ call requests

    @Transactional
    public HelpView requestCall(NewCall in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        validateCall(in);
        if (store.openCall(tenantId).isPresent()) {
            throw callAlreadyOpen();
        }
        UUID by = TenantContext.userId().orElse(null);
        UUID id;
        try {
            id = store.insertCall(tenantId, by, in.preferredDate(), in.window(), in.phone(), in.language(), in.note());
        } catch (DataIntegrityViolationException e) {
            throw callAlreadyOpen(); // two requests at once: the partial unique index let only one through
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", "REQUESTED");
        after.put("preferredDate", in.preferredDate().toString());
        after.put("window", in.window());
        after.put("noteLength", in.note() == null ? 0 : in.note().length());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CALL_REQUEST, id, "Asked for a set-up call")
                .after(after));
        return view(tenantId);
    }

    @Transactional
    public HelpView cancelCall(UUID id, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        CallRow call = store.call(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "TENANCY_HELP_CALL_NOT_FOUND", "This call request doesn't exist."));
        if (!"REQUESTED".equals(call.status()) && !"SCHEDULED".equals(call.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_HELP_CALL_NOT_OPEN",
                    "This call request is already closed.");
        }
        if (!store.cancelCall(tenantId, id, version, TenantContext.userId().orElse(null))) {
            throw versionConflict();
        }
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.CALL_REQUEST, id, "Cancelled the set-up call request")
                .before(Map.of("status", call.status())).after(Map.of("status", "CANCELLED")));
        return view(tenantId);
    }

    // ------------------------------------------------------------------ support access

    @Transactional
    public HelpView grantAccess(NewGrant in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.hours() < props.minHours() || in.hours() > props.maxHours()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_SUPPORT_ACCESS_HOURS_INVALID",
                    "Choose between " + props.minHours() + " and " + props.maxHours() + " hours.")
                    .setProperty("field", "hours");
        }
        String partnerCode = null;
        if (in.grantedTo() == SupportGrantee.PARTNER) {
            partnerCode = tenants.findById(tenantId).map(Tenant::getPartnerCode).filter(c -> !c.isBlank())
                    .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_SUPPORT_ACCESS_NO_PARTNER",
                            "No partner code was given at sign-up, so there is no partner to give access to.")
                            .setProperty("field", "grantedToKind"));
        }
        store.settleExpired(tenantId); // an earlier grant whose time passed is over; it must not block a new one
        if (store.activeGrant(tenantId).isPresent()) {
            throw alreadyActive();
        }
        UUID by = TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.FORBIDDEN,
                "COMMON_PERMISSION_DENIED", "You can't do this."));
        UUID id;
        try {
            id = store.insertGrant(tenantId, by, in.scope(), in.grantedTo(), partnerCode, in.hours(), in.note());
        } catch (DataIntegrityViolationException e) {
            throw alreadyActive(); // two grants at once: the partial unique index let only one through
        }
        GrantRow made = store.grant(tenantId, id).orElseThrow();
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("scope", in.scope().name());
        after.put("grantedTo", in.grantedTo().name());
        after.put("hours", in.hours());
        after.put("expiresAt", made.expiresAt().toString());
        after.put("noteLength", in.note() == null ? 0 : in.note().length());
        audit.record(AuditEvent.of(AuditAction.GRANT, AuditEntity.SUPPORT_ACCESS_GRANT, id,
                "Gave " + (in.grantedTo() == SupportGrantee.PARTNER ? "your partner" : "Marunthagam support") + " "
                        + (in.scope() == SupportScope.VIEW ? "view-only" : "assist") + " access for " + in.hours()
                        + (in.hours() == 1 ? " hour" : " hours")).after(after));
        return view(tenantId);
    }

    @Transactional
    public HelpView revokeAccess(UUID id, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        store.settleExpired(tenantId);
        GrantRow grant = store.grant(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "TENANCY_SUPPORT_ACCESS_NOT_FOUND", "This support access doesn't exist."));
        if (!grant.active()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_SUPPORT_ACCESS_NOT_ACTIVE",
                    "This support access has already ended.");
        }
        boolean revoked;
        try {
            revoked = store.revokeGrant(tenantId, id, version, TenantContext.userId().orElse(null));
        } catch (DataIntegrityViolationException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_SUPPORT_ACCESS_NOT_ACTIVE",
                    "This support access has already ended."); // it ran out between the check and the change
        }
        if (!revoked) {
            throw versionConflict();
        }
        audit.record(AuditEvent.of(AuditAction.REVOKE, AuditEntity.SUPPORT_ACCESS_GRANT, id,
                "Stopped " + (grant.grantedToKind() == SupportGrantee.PARTNER ? "your partner's" : "Marunthagam support's")
                        + " access")
                .before(Map.of("status", "ACTIVE")).after(Map.of("status", "REVOKED")));
        return view(tenantId);
    }

    // ------------------------------------------------------------------ helpers

    private HelpView view(UUID tenantId) {
        Map<UUID, String> names = people.names(tenantId);
        Optional<CallRow> call = store.openCall(tenantId);
        List<GrantView> grants = store.grants(tenantId, props.historySize()).stream().map(g -> grant(g, names)).toList();
        GrantView active = grants.stream().filter(GrantView::active).findFirst().orElse(null);
        if (active == null) { // an older active grant could sit beyond the history window only if there are 50+ newer
            active = store.activeGrant(tenantId).map(g -> grant(g, names)).orElse(null);
        }
        List<EventView> events = store.events(tenantId, 0, props.eventsPageSize()).stream().map(HelpService::event)
                .toList();
        String code = tenants.findById(tenantId).map(Tenant::getPartnerCode).filter(c -> !c.isBlank()).orElse(null);
        PartnerView partner = code == null ? null
                : new PartnerView(code, active != null && SupportGrantee.PARTNER.name().equals(active.grantedToKind()));
        LimitsView limits = new LimitsView(props.minHours(), props.defaultHours(), props.maxHours(),
                props.maxAdvanceDays(), props.zone(),
                props.callWindows().stream().map(w -> new CallWindowView(w.code(), w.label())).toList(),
                lookups.options(LANGUAGE_LIST).stream().map(l -> new LanguageView(l.code(), l.label())).toList());
        return new HelpView(store.databaseNow(), call.map(this::call).orElse(null), active, grants, events,
                store.countEvents(tenantId), partner, limits, new ChatView(props.chatUrl() != null, props.chatUrl()));
    }

    private CallRequestView call(CallRow c) {
        String label = props.callWindows().stream().filter(w -> w.code().equals(c.window())).map(w -> w.label())
                .findFirst().orElse(c.window());
        return new CallRequestView(c.id(), c.status(), c.preferredDate(), c.window(), label, c.phone(), c.language(),
                c.note(), c.requestedAt(), c.version(), c.helperName(), c.scheduledAt());
    }

    private static GrantView grant(GrantRow g, Map<UUID, String> names) {
        return new GrantView(g.id(), g.scope().name(), g.grantedToKind().name(), g.partnerCode(), g.effectiveStatus(),
                g.active(), g.durationHours(), g.note(), g.grantedAt(), name(names, g.grantedBy()), g.expiresAt(),
                g.active() ? g.timeLeftSeconds() : 0, g.revokedAt(), name(names, g.revokedBy()), g.version());
    }

    private static String name(Map<UUID, String> names, UUID id) {
        return id == null ? null : names.get(id);
    }

    private static EventView event(EventRow e) {
        return new EventView(e.id(), e.grantId(), e.occurredAt(), e.actorName(), e.action(), e.entityType(),
                e.entityId(), e.summary());
    }

    private void validateCall(NewCall in) {
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of(props.zone())));
        if (in.preferredDate().isBefore(today) || in.preferredDate().isAfter(today.plusDays(props.maxAdvanceDays()))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_HELP_CALL_DATE_INVALID",
                    "Pick a day from today to " + props.maxAdvanceDays() + " days ahead.")
                    .setProperty("field", "preferredDate");
        }
        if (props.callWindows().stream().noneMatch(w -> w.code().equals(in.window()))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_HELP_CALL_WINDOW_INVALID",
                    "Choose one of the times shown.").setProperty("field", "window");
        }
        if (in.language() != null && lookups.options(LANGUAGE_LIST).stream().map(LookupItem::code)
                .noneMatch(in.language()::equals)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_OPTION_INVALID",
                    "Choose one of the languages shown.").setProperty("field", "language");
        }
    }

    private static MarunthagamException callAlreadyOpen() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_HELP_CALL_ALREADY_OPEN",
                "You already have a call request open. Cancel it first to ask again.");
    }

    private static MarunthagamException alreadyActive() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_SUPPORT_ACCESS_ALREADY_ACTIVE",
                "Support access is already on. Stop it first to give it again.");
    }

    private static MarunthagamException versionConflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "This changed in the meantime. Reload the page and try again.");
    }
}

package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.repository.AccountantAccessStore;
import com.setupsworks.marunthagam.modules.identity.repository.AccountantAccessStore.Row;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Accountant (CA) access (/admin/accountant-access, PLT-27): the owner invites an outside accountant by email to see the books, GST and reports, read-only, until a chosen last day (India time). The
 * invitation is the ordinary one (so the link, the password and the sign-in are the same as for staff) with the role EXTERNAL_ACCOUNTANT, every branch and no seat of the plan. The security filter then
 * allows reads only, checks the access on every call and records each view (accountant_view); this page shows them. Ending the access (or its last day passing) stops the next call at once.
 * Needs identity.accountant.view to see and identity.accountant.manage to invite, extend, resend and end.
 */
@Service
public class AccountantAccessService {

    public static final String VIEW = "identity.accountant.view";
    public static final String MANAGE = "identity.accountant.manage";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s,;]{1,64}@[^@\\s,;]{1,190}\\.[^@\\s,;.]{2,}$");

    @Schema(name = "AccountantScope")
    public record Scope(String code, String description) {
    }

    @Schema(name = "AccountantAccessOptions")
    public record Options(int defaultDays, int maxDays, List<Scope> scope, boolean emailReady, boolean canManage) {
    }

    @Schema(name = "AccountantAccess")
    public record AccessView(String id, String fullName, String email, String status, Instant endsAt, LocalDate endsOn, Instant invitedAt, Instant acceptedAt, Instant inviteExpiresAt, String note, long views,
            Instant lastViewAt, boolean canResend, boolean canExtend, boolean canRevoke, long version) {
    }

    @Schema(name = "AccountantAccessPage")
    public record AccessPage(List<AccessView> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "AccountantView")
    public record ViewEntry(String id, Instant at, String method, String path) {
    }

    @Schema(name = "AccountantViewPage")
    public record ViewPage(List<ViewEntry> items, int page, int size, long totalItems, int totalPages) {
    }

    /** {@code id} is made by the client, so a repeated click returns the same access. {@code endsOn} is the last day the accountant can see anything. */
    @Schema(name = "InviteAccountantRequest")
    public record InviteRequest(UUID id, String fullName, String email, LocalDate endsOn, String note) {
    }

    private final AccountantAccessStore store;
    private final InvitationService invitations;
    private final AccountantAccessProperties properties;
    private final PermissionChecker permissions;
    private final EmailSender email;
    private final AuditRecorder audit;
    private final Clock clock;

    AccountantAccessService(AccountantAccessStore store, InvitationService invitations, AccountantAccessProperties properties, PermissionChecker permissions, EmailSender email, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.invitations = invitations;
        this.properties = properties;
        this.permissions = permissions;
        this.email = email;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        return new Options(properties.defaultDays(), properties.maxDays(), store.scope(properties.role()).stream().map(s -> new Scope(s.code(), s.description())).toList(), email.enabled(), permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public AccessPage list(Integer page, Integer size) {
        permissions.require(VIEW);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        var result = store.list(TenantContext.requireTenantId(), pg * sz, sz);
        Instant now = clock.instant();
        return new AccessPage(result.rows().stream().map(r -> view(r, now)).toList(), pg, sz, result.total(), (int) ((result.total() + sz - 1) / sz));
    }

    @Transactional
    public AccessView invite(InviteRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (r == null || r.id() == null) {
            throw bad("id", "Reload the page and try again.");
        }
        var existing = store.find(tenantId, r.id());
        if (existing.isPresent()) {
            return view(existing.get(), clock.instant());
        }
        String name = r.fullName() == null ? "" : r.fullName().trim();
        if (name.isEmpty() || name.length() > 100) {
            throw bad("fullName", "Enter a name of 1 to 100 characters.");
        }
        String address = r.email() == null ? "" : r.email().trim().toLowerCase(java.util.Locale.ROOT);
        if (!EMAIL.matcher(address).matches() || address.length() > 254) {
            throw bad("email", "Enter a valid email address.");
        }
        String note = r.note() == null || r.note().isBlank() ? null : r.note().trim();
        if (note != null && note.length() > 200) {
            throw bad("note", "Use at most 200 characters.");
        }
        Instant now = clock.instant();
        Instant endsAt = endsAt(r.endsOn(), now);
        if (store.findByEmail(tenantId, address).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTANT_ACCESS_EXISTS", "This accountant already has access. Extend it instead.").setProperty("field", "email");
        }
        UUID by = TenantContext.userId().orElse(null);
        var invitation = invitations.inviteExternal(new InvitationService.NewInvitation(name, address, null, properties.role(), Set.of()));
        store.insert(tenantId, r.id(), invitation.id(), endsAt, note, by, now);
        audit.record(AuditEvent.of(AuditAction.INVITE, AuditEntity.ACCOUNTANT_ACCESS, r.id(), "Invited " + name + " as an outside accountant until " + r.endsOn())
                .after(java.util.Map.of("email", address, "endsOn", r.endsOn().toString())));
        return view(store.find(tenantId, r.id()).orElseThrow(), now);
    }

    @Transactional
    public AccessView extend(UUID id, long version, LocalDate endsOn) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row row = find(id);
        Instant now = clock.instant();
        if (row.revokedAt() != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTANT_ACCESS_ENDED", "This access was ended. Invite the accountant again.");
        }
        Instant endsAt = endsAt(endsOn, now);
        if (!store.extend(tenantId, id, version, endsAt, now, TenantContext.userId().orElse(null))) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ACCOUNTANT_ACCESS, id, "Changed " + row.fullName() + "'s last day to " + endsOn)
                .before(java.util.Map.of("endsAt", row.accessEndsAt().toString())).after(java.util.Map.of("endsOn", endsOn.toString())));
        return view(find(id), now);
    }

    @Transactional
    public AccessView revoke(UUID id, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row row = find(id);
        Instant now = clock.instant();
        if (row.revokedAt() != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTANT_ACCESS_ENDED", "This access was already ended.");
        }
        if (!store.revoke(tenantId, id, version, now, TenantContext.userId().orElse(null))) {
            throw conflict();
        }
        if ("PENDING".equals(row.invitationStatus())) {
            invitations.revokeExternal(row.invitationId());
        }
        audit.record(AuditEvent.of(AuditAction.REVOKE, AuditEntity.ACCOUNTANT_ACCESS, id, "Ended " + row.fullName() + "'s accountant access"));
        return view(find(id), now);
    }

    @Transactional
    public AccessView resend(UUID id) {
        permissions.require(MANAGE);
        Row row = find(id);
        if (row.revokedAt() != null || !"PENDING".equals(row.invitationStatus())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTANT_INVITATION_NOT_PENDING", "This invitation was already accepted or ended.");
        }
        invitations.resendExternal(row.invitationId());
        return view(find(id), clock.instant());
    }

    @Transactional(readOnly = true)
    public ViewPage views(UUID id, Integer page, Integer size) {
        permissions.require(VIEW);
        find(id);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        var result = store.views(TenantContext.requireTenantId(), id, pg * sz, sz);
        return new ViewPage(result.rows().stream().map(v -> new ViewEntry(v.id().toString(), v.at(), v.method(), v.path())).toList(), pg, sz, result.total(), (int) ((result.total() + sz - 1) / sz));
    }

    // ---------------------------------------------------------------- helpers

    /** The first moment after {@code endsOn} (India time); the last day is today at the earliest and at most {@code maxDays} ahead. */
    private Instant endsAt(LocalDate endsOn, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, INDIA);
        if (endsOn == null) {
            throw bad("endsOn", "Choose the last day of access.");
        }
        if (endsOn.isBefore(today)) {
            throw bad("endsOn", "The last day can't be in the past.");
        }
        if (endsOn.isAfter(today.plusDays(properties.maxDays()))) {
            throw bad("endsOn", "Access can last at most " + properties.maxDays() + " days. Extend it later if needed.");
        }
        return endsOn.plusDays(1).atStartOfDay(INDIA).toInstant();
    }

    private Row find(UUID id) {
        return store.find(TenantContext.requireTenantId(), id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTANT_ACCESS_NOT_FOUND", "We couldn’t find that accountant."));
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTANT_ACCESS_INVALID", message).setProperty("field", field);
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private AccessView view(Row r, Instant now) {
        String status;
        if (r.revokedAt() != null || "REVOKED".equals(r.invitationStatus())) {
            status = "REVOKED";
        } else if (!r.accessEndsAt().isAfter(now)) {
            status = "ENDED";
        } else if ("ACCEPTED".equals(r.invitationStatus())) {
            status = "ACTIVE";
        } else if (r.invitationExpiresAt() != null && !r.invitationExpiresAt().isAfter(now)) {
            status = "INVITE_EXPIRED";
        } else {
            status = "INVITED";
        }
        boolean open = !status.equals("REVOKED");
        boolean pending = status.equals("INVITED") || status.equals("INVITE_EXPIRED");
        return new AccessView(r.id().toString(), r.fullName(), r.email(), status, r.accessEndsAt(), LocalDate.ofInstant(r.accessEndsAt().minusSeconds(1), INDIA), r.sentAt(), r.acceptedAt(), r.invitationExpiresAt(), r.note(),
                r.views(), r.lastViewAt(), pending && permissions.has(MANAGE), open && permissions.has(MANAGE), open && permissions.has(MANAGE), r.version());
    }
}

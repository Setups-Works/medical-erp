package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.PermissionHolders;
import com.setupsworks.marunthagam.modules.identity.repository.TenantSecurityStore;
import com.setupsworks.marunthagam.modules.identity.repository.TenantSecurityStore.Policy;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tenant security centre (/admin/security-center, SEC-12): a score out of 100 from weighted checks (the checks, weights and advice are reference data; the test of each is here), how many people hold a passkey,
 * who can manage users, the live sessions and the devices people use, the recent risky events and what to do next. Owners and administrators can see it; ending a session and changing the policy need
 * security.centre.manage. Thresholds are configuration ({@code meno.identity.security-centre}).
 */
@Service
@EnableConfigurationProperties({ SecurityCentreProperties.class, IdentityWebAuthnProperties.class })
public class SecurityCentreService {

    public static final String VIEW = "security.centre.view";
    public static final String MANAGE = "security.centre.manage";

    @Schema(name = "TenantSecurityCheck")
    public record CheckView(String code, String label, boolean passed, int weight, String recommendation, String detail) {
    }

    @Schema(name = "TenantSecurityCoverage")
    public record Coverage(long admins, long adminsWithPasskey, long users, long usersWithPasskey, int adminPercent, int userPercent) {
    }

    @Schema(name = "TenantSecurityAdmin")
    public record AdminView(String id, String name, String email, int passkeys, Instant lastLoginAt) {
    }

    @Schema(name = "TenantSecuritySession")
    public record SessionView(String id, String userId, String userName, String device, String ip, Instant startedAt, Instant lastUsedAt, boolean canEnd) {
    }

    @Schema(name = "TenantSecurityDevice")
    public record DeviceView(String userName, String device, Instant firstSeen, Instant lastSeen) {
    }

    @Schema(name = "TenantSecurityEvent")
    public record EventView(String id, String userName, String kind, String network, String device, String detail, Instant at) {
    }

    @Schema(name = "TenantSecurityEventPage")
    public record EventPage(List<EventView> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "TenantSecurityPolicy")
    public record PolicyView(boolean alertNewDevice, boolean alertNewNetwork, boolean stepUpRisky, boolean saved, Long version, boolean passkeysAvailable, boolean canManage) {
    }

    @Schema(name = "SavePolicyRequest")
    public record PolicyRequest(Boolean alertNewDevice, Boolean alertNewNetwork, Boolean stepUpRisky) {
    }

    @Schema(name = "TenantSecurityCentre")
    public record Centre(int score, String level, List<CheckView> checks, List<String> recommendations, Coverage coverage, List<AdminView> admins, List<SessionView> sessions, List<DeviceView> devices, List<EventView> events,
            PolicyView policy) {
    }

    private final TenantSecurityStore store;
    private final SecurityCentreProperties properties;
    private final IdentityWebAuthnProperties webauthn;
    private final PermissionHolders holders;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    SecurityCentreService(TenantSecurityStore store, SecurityCentreProperties properties, IdentityWebAuthnProperties webauthn, PermissionHolders holders, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.webauthn = webauthn;
        this.holders = holders;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Centre centre() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Instant now = clock.instant();
        Policy policy = store.policy(tenantId).orElse(defaults());
        var admins = store.people(tenantId, holders.activeUserIds(tenantId, properties.adminPermission()));
        long adminsWithKey = admins.stream().filter(a -> a.passkeys() > 0).count();
        long users = store.activeUsers(tenantId);
        long usersWithKey = store.usersWithPasskey(tenantId);
        long stale = store.staleUsers(tenantId, now.minus(Duration.ofDays(properties.staleDays())));
        long failedStepUps = store.countEvents(tenantId, "STEP_UP_FAILED", now.minus(Duration.ofDays(properties.eventDays())));
        List<CheckView> checks = new ArrayList<>();
        int total = 0;
        int earned = 0;
        for (var c : store.checks()) {
            boolean ok;
            String detail;
            switch (c.code()) {
                case "ADMIN_PASSKEYS" -> {
                    ok = !admins.isEmpty() && adminsWithKey == admins.size();
                    detail = adminsWithKey + " of " + admins.size() + " have a passkey";
                }
                case "STEP_UP" -> {
                    ok = policy.stepUpRisky();
                    detail = ok ? "On" : "Off";
                }
                case "NEW_DEVICE_ALERTS" -> {
                    ok = policy.alertNewDevice() && policy.alertNewNetwork();
                    detail = ok ? "On" : "Off";
                }
                case "NO_STALE_USERS" -> {
                    ok = stale == 0;
                    detail = stale + " not signed in for " + properties.staleDays() + " days";
                }
                case "FEW_ADMINS" -> {
                    ok = admins.size() <= properties.maxAdmins();
                    detail = admins.size() + " can manage users";
                }
                case "NO_FAILED_STEP_UP" -> {
                    ok = failedStepUps == 0;
                    detail = failedStepUps + " in the last " + properties.eventDays() + " days";
                }
                default -> {
                    ok = true;
                    detail = "";
                }
            }
            total += c.weight();
            earned += ok ? c.weight() : 0;
            checks.add(new CheckView(c.code(), c.label(), ok, c.weight(), c.recommendation(), detail));
        }
        int score = total == 0 ? 0 : Math.round(earned * 100f / total);
        List<String> recommendations = checks.stream().filter(c -> !c.passed()).sorted(Comparator.comparingInt(CheckView::weight).reversed()).map(CheckView::recommendation).toList();
        boolean canManage = permissions.has(MANAGE);
        var sessions = store.sessions(tenantId, now).stream().map(s -> new SessionView(s.familyId().toString(), s.userId().toString(), s.userName(), s.userAgent(), s.ip(), s.startedAt(), s.lastUsedAt(), canManage)).toList();
        var devices = store.devices(tenantId, now.minus(Duration.ofDays(properties.staleDays())), 50).stream().map(d -> new DeviceView(d.userName(), d.label(), d.firstSeen(), d.lastSeen())).toList();
        var events = store.events(tenantId, 0, 10).rows().stream().map(SecurityCentreService::view).toList();
        return new Centre(score, score >= 80 ? "GOOD" : score >= 50 ? "FAIR" : "POOR", checks, recommendations,
                new Coverage(admins.size(), adminsWithKey, users, usersWithKey, percent(adminsWithKey, admins.size()), percent(usersWithKey, users)),
                admins.stream().map(a -> new AdminView(a.id().toString(), a.name(), a.email(), a.passkeys(), a.lastLoginAt())).toList(), sessions, devices, events, policyView(policy, store.policy(tenantId).isPresent(), canManage));
    }

    @Transactional(readOnly = true)
    public EventPage events(Integer page, Integer size) {
        permissions.require(VIEW);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        var result = store.events(TenantContext.requireTenantId(), pg * sz, sz);
        return new EventPage(result.rows().stream().map(SecurityCentreService::view).toList(), pg, sz, result.total(), (int) ((result.total() + sz - 1) / sz));
    }

    @Transactional
    public void endSession(UUID familyId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = store.endSession(tenantId, familyId, clock.instant()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SECURITY_SESSION_NOT_FOUND", "That session is already signed out or isn't yours to end."));
        store.insertEvent(tenantId, userId, "SESSION_ENDED", null, null, "Ended by a security administrator", clock.instant());
        audit.record(AuditEvent.of(AuditAction.REVOKE, AuditEntity.SECURITY_POLICY, familyId, "Signed a session out from the security centre"));
    }

    @Transactional(readOnly = true)
    public PolicyView policy() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        var saved = store.policy(tenantId);
        return policyView(saved.orElse(defaults()), saved.isPresent(), permissions.has(MANAGE));
    }

    @Transactional
    public PolicyView savePolicy(Long version, PolicyRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        boolean device = Boolean.TRUE.equals(r == null ? null : r.alertNewDevice());
        boolean network = Boolean.TRUE.equals(r == null ? null : r.alertNewNetwork());
        boolean stepUp = Boolean.TRUE.equals(r == null ? null : r.stepUpRisky());
        if (stepUp && !webauthn.configured()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PASSKEY_NOT_CONFIGURED", "Passkeys are not set up on this server yet, so the passkey check can't be switched on.").setProperty("field", "stepUpRisky");
        }
        Instant now = clock.instant();
        UUID by = TenantContext.userId().orElse(null);
        var existing = store.policy(tenantId);
        if (existing.isEmpty()) {
            store.insertPolicy(tenantId, device, network, stepUp, by, now);
        } else if (version == null || !store.updatePolicy(tenantId, version, device, network, stepUp, by, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SECURITY_POLICY, "policy", "Changed the security policy")
                .after(Map.of("alertNewDevice", device, "alertNewNetwork", network, "stepUpRisky", stepUp)));
        return policy();
    }

    private PolicyView policyView(Policy p, boolean saved, boolean canManage) {
        return new PolicyView(p.alertNewDevice(), p.alertNewNetwork(), p.stepUpRisky(), saved, saved ? p.version() : null, webauthn.configured(), canManage);
    }

    private static Policy defaults() {
        return new Policy(true, true, false, 0);
    }

    private static int percent(long part, long whole) {
        return whole == 0 ? 0 : (int) (part * 100 / whole);
    }

    private static EventView view(TenantSecurityStore.Event e) {
        return new EventView(e.id().toString(), e.userName(), e.kind(), e.network(), e.device(), e.detail(), e.at());
    }
}

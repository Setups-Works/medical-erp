package com.setupsworks.marunthagam.modules.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.repository.TenantPolicyStore;
import com.setupsworks.marunthagam.modules.identity.repository.TenantPolicyStore.Policy;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.security.TenantPolicyGate;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tenant security policies (/admin/security, PLT-35): the business's password rules (length and which kinds of character), which roles must sign in with a passkey (and the grace days they have), how long a session may
 * sit idle and last in all, and whether counter billing needs a registered device. Nothing saved means the system's standard (the configured minimum length, no other rule, no limits, no binding). The rules are
 * enforced where they act: password checks when a password is set, the session limits at every refresh, the passkey rule at sign-in and by the request filter, device binding by the request filter. Needs
 * security.policy.view to see and security.policy.manage to change.
 */
@Service
public class TenantSecurityPolicyService {

    public static final String VIEW = "security.policy.view";
    public static final String MANAGE = "security.policy.manage";
    private static final TypeReference<List<String>> LIST = new TypeReference<>() { };

    @Schema(name = "SecurityPolicyRole")
    public record RoleOption(String code, String label) {
    }

    @Schema(name = "SecurityPolicySettings")
    public record View(int minPasswordLength, boolean requireUpper, boolean requireLower, boolean requireDigit, boolean requireSymbol, int idleMinutes, int sessionMaxHours, List<String> mfaRoles, int mfaGraceDays, boolean bindCounterDevices,
            boolean saved, Long version, int standardMinLength, List<RoleOption> roleOptions, boolean passkeysConfigured, boolean canManage) {
    }

    @Schema(name = "SaveTenantSecurityPolicyRequest")
    public record SaveRequest(Integer minPasswordLength, Boolean requireUpper, Boolean requireLower, Boolean requireDigit, Boolean requireSymbol, Integer idleMinutes, Integer sessionMaxHours, List<String> mfaRoles, Integer mfaGraceDays,
            Boolean bindCounterDevices) {
    }

    /** The limits a refresh is held to; 0 = none. */
    public record Limits(int idleMinutes, int sessionMaxHours) {
    }

    private final TenantPolicyStore store;
    private final IdentityProperties identity;
    private final IdentityWebAuthnProperties webauthn;
    private final PermissionChecker permissions;
    private final TenantPolicyGate gate;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    TenantSecurityPolicyService(TenantPolicyStore store, IdentityProperties identity, IdentityWebAuthnProperties webauthn, PermissionChecker permissions, TenantPolicyGate gate, AuditRecorder audit, JsonMapper json, Clock clock) {
        this.store = store;
        this.identity = identity;
        this.webauthn = webauthn;
        this.permissions = permissions;
        this.gate = gate;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public View get() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return view(store.find(tenantId).orElse(null));
    }

    @Transactional
    public View save(Long version, SaveRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        int length = r == null || r.minPasswordLength() == null ? identity.minPasswordLength() : r.minPasswordLength();
        if (length < 8 || length > 128) {
            throw bad("minPasswordLength", "Choose a minimum length from 8 to 128.");
        }
        int idle = r.idleMinutes() == null ? 0 : r.idleMinutes();
        if (idle != 0 && (idle < 5 || idle > 1440)) {
            throw bad("idleMinutes", "Choose 0 (no limit) or 5 to 1440 minutes.");
        }
        int session = r.sessionMaxHours() == null ? 0 : r.sessionMaxHours();
        if (session != 0 && (session < 1 || session > 720)) {
            throw bad("sessionMaxHours", "Choose 0 (no limit) or 1 to 720 hours.");
        }
        int grace = r.mfaGraceDays() == null ? 7 : r.mfaGraceDays();
        if (grace < 0 || grace > 30) {
            throw bad("mfaGraceDays", "Choose 0 to 30 days.");
        }
        Set<String> allowed = new LinkedHashSet<>(store.passkeyRoles(PasskeyService.MANAGE).stream().map(TenantPolicyStore.Role::code).toList());
        Set<String> roles = new LinkedHashSet<>();
        for (String role : r.mfaRoles() == null ? List.<String>of() : r.mfaRoles()) {
            if (role == null || !allowed.contains(role)) {
                throw bad("mfaRoles", "Choose roles from the list: only a role that can register a passkey can be required to use one.");
            }
            roles.add(role);
        }
        if (!roles.isEmpty() && !webauthn.configured()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PASSKEY_NOT_CONFIGURED", "Passkeys are not set up on this server yet, so a role can't be required to use one.").setProperty("field", "mfaRoles");
        }
        var existing = store.find(tenantId);
        Instant now = clock.instant();
        boolean hadRoles = existing.isPresent() && !read(existing.get().mfaRoles()).isEmpty();
        // The grace starts when the rule is first switched on (and again when it is switched off and on).
        Instant enforcedFrom = roles.isEmpty() ? null : hadRoles ? existing.get().mfaEnforcedFrom() : now;
        Policy next = new Policy(length, Boolean.TRUE.equals(r.requireUpper()), Boolean.TRUE.equals(r.requireLower()), Boolean.TRUE.equals(r.requireDigit()), Boolean.TRUE.equals(r.requireSymbol()), idle, session,
                json.writeValueAsString(new ArrayList<>(roles)), grace, enforcedFrom, Boolean.TRUE.equals(r.bindCounterDevices()), 0);
        UUID by = TenantContext.userId().orElse(null);
        if (existing.isEmpty()) {
            store.insert(tenantId, next, by, now);
        } else if (version == null || !store.update(tenantId, next, version, by, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        gate.evict(tenantId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SECURITY_POLICY_SETTING, "policy", "Changed the security policies")
                .after(Map.of("minPasswordLength", length, "idleMinutes", idle, "sessionMaxHours", session, "mfaRoles", new ArrayList<>(roles), "bindCounterDevices", next.bindCounterDevices())));
        return view(store.find(tenantId).orElseThrow());
    }

    /** Checks a new password against the business's rules; throws 400 with the first rule it breaks. Without a saved policy only the standard length applies. */
    public void checkPassword(UUID tenantId, String raw) {
        var p = store.find(tenantId).orElse(null);
        int min = p == null ? identity.minPasswordLength() : p.minPasswordLength();
        if (raw == null || raw.length() < min) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IDENTITY_PASSWORD_TOO_SHORT", "Use at least " + min + " characters for the password.");
        }
        if (p == null) {
            return;
        }
        if (p.requireUpper() && raw.chars().noneMatch(Character::isUpperCase)) {
            throw weak("an upper-case letter");
        }
        if (p.requireLower() && raw.chars().noneMatch(Character::isLowerCase)) {
            throw weak("a lower-case letter");
        }
        if (p.requireDigit() && raw.chars().noneMatch(Character::isDigit)) {
            throw weak("a digit");
        }
        if (p.requireSymbol() && raw.chars().allMatch(c -> Character.isLetterOrDigit(c) || Character.isWhitespace(c))) {
            throw weak("a symbol such as ! or #");
        }
    }

    /** The idle and total limits of a session (0 = none); the sign-in refresh calls this. */
    public Limits limits(UUID tenantId) {
        return store.find(tenantId).map(p -> new Limits(p.idleMinutes(), p.sessionMaxHours())).orElse(new Limits(0, 0));
    }

    /** The minimum length that applies to this business (its own or the standard). */
    public int minLength(UUID tenantId) {
        return store.find(tenantId).map(Policy::minPasswordLength).orElse(identity.minPasswordLength());
    }

    /** True when {@code roles} include one the business requires to use a passkey. */
    public boolean passkeyRequired(UUID tenantId, Set<String> roles) {
        return store.find(tenantId).map(p -> read(p.mfaRoles()).stream().anyMatch(roles::contains)).orElse(false);
    }

    private View view(Policy p) {
        List<RoleOption> options = store.passkeyRoles(PasskeyService.MANAGE).stream().map(o -> new RoleOption(o.code(), o.label())).toList();
        boolean canManage = permissions.has(MANAGE);
        if (p == null) {
            return new View(identity.minPasswordLength(), false, false, false, false, 0, 0, List.of(), 7, false, false, null, identity.minPasswordLength(), options, webauthn.configured(), canManage);
        }
        return new View(p.minPasswordLength(), p.requireUpper(), p.requireLower(), p.requireDigit(), p.requireSymbol(), p.idleMinutes(), p.sessionMaxHours(), read(p.mfaRoles()), p.mfaGraceDays(), p.bindCounterDevices(), true, p.version(),
                identity.minPasswordLength(), options, webauthn.configured(), canManage);
    }

    private List<String> read(String text) {
        return json.readValue(text, LIST);
    }

    private static MarunthagamException weak(String need) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "IDENTITY_PASSWORD_WEAK", "The password must include " + need + ".");
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "SECURITY_POLICY_INVALID", message).setProperty("field", field);
    }
}

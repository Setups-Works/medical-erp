package com.setupsworks.marunthagam.modules.developer.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.crypto.OneTimeTokens;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.developer.repository.ApiClientStore;
import com.setupsworks.marunthagam.modules.developer.repository.ApiClientStore.Endpoint;
import com.setupsworks.marunthagam.modules.developer.repository.ApiClientStore.Key;
import com.setupsworks.marunthagam.modules.developer.repository.ApiClientStore.Scope;
import com.setupsworks.marunthagam.modules.developer.repository.ApiClientStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * API keys (ADM-12, /admin/api-keys). Only a hash of the secret is kept, so it is shown once. A person can give a key
 * only what they may do themselves.
 */
@Service
public class ApiKeyService {

    public static final String VIEW = "developer.key.view";
    public static final String MANAGE = "developer.key.manage";
    static final int USAGE_DAYS = 30;
    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final ApiClientStore store;
    private final DeveloperProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ApiKeyService(ApiClientStore store, DeveloperProperties properties, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** OWNER_LEFT: the person who made it was deactivated, so it stopped. */
    public enum KeyStatus { ACTIVE, EXPIRED, OWNER_LEFT, REVOKED }

    @Schema(name = "ApiKey")
    public record KeyView(UUID id, String name, String clientId, String secretHint, List<String> scopes,
            int requestsPerMinute, List<String> allowedIps, LocalDate expiresOn, KeyStatus status, String ownerName,
            Instant createdAt, Instant lastUsedAt, Instant oldSecretUntil, long calls, long refused, long failed,
            long version) {
    }

    @Schema(name = "ApiKeyEndpoint")
    public record EndpointView(String method, String path, String summary) {
    }

    /** {@code mayGrant}: the signed-in person holds everything this scope needs. */
    @Schema(name = "ApiKeyScope")
    public record ScopeView(String code, String label, String description, boolean writes, boolean personalData,
            boolean mayGrant, List<EndpointView> endpoints) {
    }

    @Schema(name = "ApiKeyList")
    public record KeyList(List<KeyView> items, List<ScopeView> scopes, boolean canManage, int maxKeys,
            int defaultRequestsPerMinute, int maxRequestsPerMinute, LocalDate defaultExpiresOn, int usageDays,
            long tokenSeconds, long renewalOverlapHours) {
    }

    /** {@code secret} exists only in this answer. */
    @Schema(name = "ApiKeySecret")
    public record KeySecret(KeyView key, String secret) {
    }

    public record KeyInput(String name, List<String> scopes, Integer requestsPerMinute, List<String> allowedIps,
            LocalDate expiresOn) {
    }

    @Transactional(readOnly = true)
    public KeyList list() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return new KeyList(store.list(tenantId, since()).stream().map(this::view).toList(), scopes(),
                permissions.has(MANAGE), properties.maxKeys(), properties.defaultRequestsPerMinute(),
                properties.maxRequestsPerMinute(), today().plusDays(properties.defaultExpiryDays()), USAGE_DAYS,
                properties.tokenTtl().toSeconds(), properties.renewalOverlap().toHours());
    }

    @Transactional
    public KeySecret create(KeyInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Values values = checked(in, List.of());
        if (store.working(tenantId) >= properties.maxKeys()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DEVELOPER_KEY_LIMIT",
                    "You already have " + properties.maxKeys() + " keys. Revoke one you no longer use.");
        }
        UUID id = Uuids.v7();
        String secret = newSecret();
        String clientId = "meno_" + UUID.randomUUID().toString().replace("-", "");
        try {
            store.insert(tenantId, id, values, clientId, OneTimeTokens.sha256Hex(secret), hint(secret), me(),
                    clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.API_KEY, id, "Made the API key " + values.name())
                .after(snapshot(values)));
        return new KeySecret(view(find(tenantId, id)), secret);
    }

    @Transactional
    public KeyView update(UUID id, long version, KeyInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Key before = working(tenantId, id);
        Values values = checked(in, before.scopes());
        try {
            if (!store.update(tenantId, id, version, values, me(), clock.instant())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                        "Someone else changed this just now. Reload to see the latest and try again.");
            }
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.API_KEY, id, "Changed the API key " + values.name())
                .before(snapshot(new Values(before.name(), before.scopes(), before.requestsPerMinute(),
                        before.allowedIps(), before.expiresOn())))
                .after(snapshot(values)));
        return view(find(tenantId, id));
    }

    @Transactional
    public KeySecret renew(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Key key = working(tenantId, id);
        String secret = newSecret();
        Instant now = clock.instant();
        store.renew(tenantId, id, OneTimeTokens.sha256Hex(secret), hint(secret), now.plus(properties.renewalOverlap()),
                me(), now);
        audit.record(AuditEvent.of(AuditAction.RESET, AuditEntity.API_KEY, id,
                "Made a new secret for the API key " + key.name()));
        return new KeySecret(view(find(tenantId, id)), secret);
    }

    /** Stops the key at once. Revoking twice changes nothing. */
    @Transactional
    public KeyView revoke(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Key key = find(tenantId, id);
        if (store.revoke(tenantId, id, me(), clock.instant())) {
            audit.record(AuditEvent.of(AuditAction.REVOKE, AuditEntity.API_KEY, id, "Revoked the API key " + key.name()));
        }
        return view(find(tenantId, id));
    }

    // ---------------------------------------------------------------- helpers

    private List<ScopeView> scopes() {
        Map<String, List<EndpointView>> endpoints = store.endpoints().stream().collect(Collectors.groupingBy(
                Endpoint::scope, Collectors.mapping(e -> new EndpointView(e.method(), e.path(), e.summary()),
                        Collectors.toList())));
        return store.scopes().stream().map(s -> new ScopeView(s.code(), s.label(), s.description(), s.writes(),
                s.personalData(), mayGrant(s), endpoints.getOrDefault(s.code(), List.of()))).toList();
    }

    private boolean mayGrant(Scope s) {
        return s.permissions().stream().allMatch(permissions::has);
    }

    /** {@code had}: scopes the key already has may stay, even when this person couldn't have given them. */
    private Values checked(KeyInput in, List<String> had) {
        Map<String, Scope> known = store.scopes().stream().collect(Collectors.toMap(Scope::code, s -> s));
        List<String> scopes = in.scopes().stream().distinct().toList();
        if (scopes.stream().anyMatch(s -> !known.containsKey(s))) {
            throw bad("DEVELOPER_SCOPE_UNKNOWN", "Choose what the key may do from the list.");
        }
        if (scopes.stream().anyMatch(s -> !had.contains(s) && !mayGrant(known.get(s)))) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "DEVELOPER_SCOPE_NOT_YOURS",
                    "You can only allow a key to do what you may do yourself.");
        }
        int rate = in.requestsPerMinute() == null ? properties.defaultRequestsPerMinute() : in.requestsPerMinute();
        if (rate < 1 || rate > properties.maxRequestsPerMinute()) {
            throw bad("DEVELOPER_RATE_INVALID", "Enter between 1 and " + properties.maxRequestsPerMinute() + " calls a minute.");
        }
        if (in.expiresOn() != null && in.expiresOn().isBefore(today())) {
            throw bad("DEVELOPER_EXPIRY_PAST", "Choose today or a later date.");
        }
        List<String> ips = in.allowedIps() == null ? List.of()
                : in.allowedIps().stream().map(String::trim).filter(s -> !s.isEmpty()).distinct().toList();
        if (ips.stream().anyMatch(a -> !isAddress(a))) {
            throw bad("DEVELOPER_ADDRESS_INVALID", "Enter IP addresses like 203.0.113.7 or ranges like 203.0.113.0/24.");
        }
        return new Values(in.name().trim(), scopes, rate, ips, in.expiresOn());
    }

    /** Numbers only, so a host name never causes a look-up. */
    static boolean isAddress(String a) {
        if (!a.matches("[0-9a-fA-F.:]+(/\\d{1,3})?") || !(a.contains(".") || a.contains(":"))) {
            return false;
        }
        try {
            new IpAddressMatcher(a);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private Key working(UUID tenantId, UUID id) {
        Key key = find(tenantId, id);
        if (key.revokedAt() != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DEVELOPER_KEY_REVOKED", "This key was revoked. Make a new one.");
        }
        return key;
    }

    private Key find(UUID tenantId, UUID id) {
        return store.find(tenantId, id, since()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "DEVELOPER_KEY_NOT_FOUND", "API key not found."));
    }

    private KeyView view(Key k) {
        KeyStatus status = k.revokedAt() != null ? KeyStatus.REVOKED
                : !k.ownerActive() ? KeyStatus.OWNER_LEFT
                : k.expiresOn() != null && k.expiresOn().isBefore(today()) ? KeyStatus.EXPIRED : KeyStatus.ACTIVE;
        boolean oldWorks = k.previousValidUntil() != null && k.previousValidUntil().isAfter(clock.instant());
        return new KeyView(k.id(), k.name(), k.clientId(), k.secretHint(), k.scopes(), k.requestsPerMinute(),
                k.allowedIps(), k.expiresOn(), status, k.ownerName(), k.createdAt(), k.lastUsedAt(),
                oldWorks ? k.previousValidUntil() : null, k.calls(), k.refused(), k.failed(), k.version());
    }

    private static Map<String, Object> snapshot(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("access", v.scopes());
        m.put("requestsPerMinute", v.requestsPerMinute());
        m.put("allowedAddresses", v.allowedIps());
        m.put("expiresOn", v.expiresOn() == null ? "never" : v.expiresOn().toString());
        return m;
    }

    private static String newSecret() {
        return "msk_" + OneTimeTokens.newToken();
    }

    private static String hint(String secret) {
        return secret.substring(secret.length() - 4);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private LocalDate since() {
        return today().minusDays(USAGE_DAYS - 1L);
    }

    private static UUID me() {
        return TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Please sign in."));
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "DEVELOPER_KEY_NAME_TAKEN", "You already have a key with that name.");
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}

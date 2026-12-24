package com.setupsworks.marunthagam.modules.identity.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.WebAuthn;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.identity.repository.TenantSecurityStore;
import com.setupsworks.marunthagam.modules.identity.repository.TenantSecurityStore.Challenge;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Passkeys (WebAuthn) for owners and administrators (SEC-13): a person registers, lists and removes their own passkeys. The ceremony checks are {@link WebAuthn} (the same ones the staff hardware keys use);
 * a challenge is random, valid for {@code meno.identity.webauthn.challenge-seconds} and used once. Needs security.passkey.manage; without {@code meno.identity.webauthn} (site and origins) passkeys are off.
 */
@Service
public class PasskeyService {

    public static final String MANAGE = "security.passkey.manage";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Schema(name = "PasskeyView")
    public record PasskeyView(String id, String label, Instant createdAt, Instant lastUsedAt) {
    }

    @Schema(name = "PasskeyList")
    public record PasskeyList(boolean configured, int max, List<PasskeyView> items) {
    }

    @Schema(name = "PasskeyRegistrationOptions")
    public record Options(String challengeId, Map<String, Object> publicKey) {
    }

    @Schema(name = "RegisterPasskeyRequest")
    public record RegisterRequest(String challengeId, String label, String clientDataJSON, String attestationObject) {
    }

    private final TenantSecurityStore store;
    private final IdentityWebAuthnProperties props;
    private final AppUserRepository users;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final com.setupsworks.marunthagam.security.TenantPolicyGate gate;

    PasskeyService(TenantSecurityStore store, IdentityWebAuthnProperties props, AppUserRepository users, PermissionChecker permissions, AuditRecorder audit, Clock clock, com.setupsworks.marunthagam.security.TenantPolicyGate gate) {
        this.gate = gate;
        this.store = store;
        this.props = props;
        this.users = users;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PasskeyList list() {
        permissions.require(MANAGE);
        return new PasskeyList(props.configured(), props.maxPasskeys(), store.passkeys(tenant(), me()).stream().map(PasskeyService::view).toList());
    }

    @Transactional
    public Options options() {
        permissions.require(MANAGE);
        requireConfigured();
        UUID tenantId = tenant();
        UUID userId = me();
        var have = store.passkeys(tenantId, userId);
        if (have.size() >= props.maxPasskeys()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PASSKEY_LIMIT", "You can register up to " + props.maxPasskeys() + " passkeys. Remove one first.");
        }
        AppUser user = users.findById(userId).orElseThrow();
        UUID id = Uuids.v7();
        byte[] challenge = new byte[32];
        RANDOM.nextBytes(challenge);
        store.insertChallenge(tenantId, id, userId, "REGISTER", challenge, clock.instant().plus(Duration.ofSeconds(props.challengeSeconds())));
        Map<String, Object> pk = new LinkedHashMap<>();
        pk.put("challenge", WebAuthn.b64(challenge));
        pk.put("rp", Map.of("id", props.rpId(), "name", props.rpName()));
        pk.put("user", Map.of("id", WebAuthn.b64(userId.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)), "name", user.getEmail(), "displayName", user.getFullName()));
        pk.put("pubKeyCredParams", List.of(Map.of("type", "public-key", "alg", WebAuthn.ALG_ES256)));
        pk.put("timeout", props.challengeSeconds() * 1000L);
        pk.put("attestation", "none");
        List<Map<String, String>> exclude = new ArrayList<>();
        for (var k : have) {
            exclude.add(Map.of("type", "public-key", "id", WebAuthn.b64(k.credentialId())));
        }
        pk.put("excludeCredentials", exclude);
        pk.put("authenticatorSelection", Map.of("residentKey", "preferred", "userVerification", "preferred"));
        return new Options(id.toString(), pk);
    }

    @Transactional
    public PasskeyView register(RegisterRequest r) {
        permissions.require(MANAGE);
        requireConfigured();
        UUID tenantId = tenant();
        UUID userId = me();
        String label = r == null || r.label() == null ? "" : r.label().trim();
        if (label.isEmpty() || label.length() > 60) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PASSKEY_INVALID", "Name the passkey in 1 to 60 characters.").setProperty("field", "label");
        }
        Instant now = clock.instant();
        Challenge c = challenge(r.challengeId()).filter(x -> x.kind().equals("REGISTER") && x.userId().equals(userId) && x.tenantId().equals(tenantId)).orElseThrow(PasskeyService::expired);
        if (c.usedAt() != null || !c.expiresAt().isAfter(now) || !store.useChallenge(c.id(), now)) {
            throw expired();
        }
        WebAuthn.NewCredential cred;
        try {
            cred = WebAuthn.register(r.clientDataJSON(), r.attestationObject(), c.challenge(), props.rpId(), Set.copyOf(props.origins()));
        } catch (WebAuthn.Failure f) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PASSKEY_REJECTED", f.getMessage());
        }
        if (store.credentialExists(cred.credentialId())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PASSKEY_EXISTS", "This passkey is already registered.");
        }
        if (store.passkeys(tenantId, userId).size() >= props.maxPasskeys()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PASSKEY_LIMIT", "You can register up to " + props.maxPasskeys() + " passkeys. Remove one first.");
        }
        UUID id = Uuids.v7();
        store.insertPasskey(tenantId, id, userId, cred.credentialId(), cred.publicKey(), cred.signCount(), label, now);
        store.insertEvent(tenantId, userId, "PASSKEY_ADDED", null, null, label, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PASSKEY, id, "Registered a passkey: " + label));
        gate.evict(tenantId);
        return store.passkeys(tenantId, userId).stream().filter(k -> k.id().equals(id)).map(PasskeyService::view).findFirst().orElseThrow();
    }

    @Transactional
    public void remove(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = tenant();
        UUID userId = me();
        String label = store.deletePasskey(tenantId, userId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PASSKEY_NOT_FOUND", "We couldn’t find that passkey."));
        store.insertEvent(tenantId, userId, "PASSKEY_REMOVED", null, null, label, clock.instant());
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.PASSKEY, id, "Removed the passkey " + label));
        gate.evict(tenantId);
    }

    private java.util.Optional<Challenge> challenge(String id) {
        try {
            return store.challenge(UUID.fromString(id));
        } catch (IllegalArgumentException | NullPointerException e) {
            return java.util.Optional.empty();
        }
    }

    private void requireConfigured() {
        if (!props.configured()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PASSKEY_NOT_CONFIGURED", "Passkeys are not set up on this server yet.");
        }
    }

    private static MarunthagamException expired() {
        return new MarunthagamException(HttpStatus.UNAUTHORIZED, "PASSKEY_CHALLENGE_INVALID", "The passkey check expired or did not match. Start again.");
    }

    private static PasskeyView view(TenantSecurityStore.Passkey k) {
        return new PasskeyView(k.id().toString(), k.label(), k.createdAt(), k.lastUsedAt());
    }

    private static UUID tenant() {
        return TenantContext.requireTenantId();
    }

    private static UUID me() {
        return TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED, "COMMON_UNAUTHENTICATED", "Sign in to continue."));
    }
}

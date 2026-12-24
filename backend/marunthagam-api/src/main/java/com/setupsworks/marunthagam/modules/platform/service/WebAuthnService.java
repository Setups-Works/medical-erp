package com.setupsworks.marunthagam.modules.platform.service;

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

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.crypto.WebAuthn;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Challenge;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.KeyMaterial;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hardware-key (WebAuthn) registration and sign-in ceremonies for staff (SEC-06). A challenge is random, stored, valid
 * for {@code mfa_challenge_seconds} and used once; the crypto checks live in {@link WebAuthn}.
 */
@Service
public class WebAuthnService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_KEYS = 5;

    public record SignInChallenge(UUID challengeId, String challenge, String rpId, List<String> credentialIds,
            long timeoutSeconds) {
    }

    public record RegistrationOptions(UUID challengeId, Map<String, Object> publicKey) {
    }

    private final PrivilegedStore store;
    private final ReleaseStore changes;
    private final WebAuthnProperties props;
    private final Clock clock;

    WebAuthnService(PrivilegedStore store, ReleaseStore changes, WebAuthnProperties props, Clock clock) {
        this.store = store;
        this.changes = changes;
        this.props = props;
        this.clock = clock;
    }

    public boolean configured() {
        return props.configured();
    }

    private void requireConfigured() {
        if (!props.configured()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_WEBAUTHN_NOT_CONFIGURED",
                    "Hardware keys are not set up on this server yet.");
        }
    }

    private int challengeSeconds() {
        return store.setting("mfa_challenge_seconds").map(PrivilegedStore.Setting::value).orElse(300);
    }

    private byte[] newChallenge(UUID id, UUID userId, String kind, Instant now) {
        byte[] challenge = new byte[32];
        RANDOM.nextBytes(challenge);
        store.insertChallenge(id, userId, kind, challenge, now.plus(Duration.ofSeconds(challengeSeconds())));
        return challenge;
    }

    /** Called by sign-in once the password is right and the person has a key. Runs inside the caller's transaction. */
    public SignInChallenge signInChallenge(UUID userId, List<KeyMaterial> keys) {
        requireConfigured();
        UUID id = Uuids.v7();
        byte[] challenge = newChallenge(id, userId, "SIGN_IN", clock.instant());
        return new SignInChallenge(id, WebAuthn.b64(challenge), props.rpId(),
                keys.stream().map(k -> WebAuthn.b64(k.credentialId())).toList(), challengeSeconds());
    }

    /** Checks the key's answer; returns the staff member it proves. Runs inside the caller's transaction. */
    public UUID verifySignIn(UUID challengeId, String credentialId, String clientData, String authenticatorData, String signature) {
        requireConfigured();
        Instant now = clock.instant();
        Challenge c = store.challenge(challengeId).filter(x -> x.kind().equals("SIGN_IN")).orElseThrow(WebAuthnService::invalid);
        if (c.usedAt() != null || !c.expiresAt().isAfter(now) || !store.useChallenge(c.id(), now)) {
            throw invalid();
        }
        KeyMaterial key = store.keyMaterialByCredential(c.userId(), WebAuthn.fromB64(credentialId)).orElseThrow(WebAuthnService::invalid);
        long count;
        try {
            count = WebAuthn.assertion(clientData, authenticatorData, signature, c.challenge(), props.rpId(),
                    Set.copyOf(props.origins()), key.publicKey(), key.signCount());
        } catch (WebAuthn.Failure f) {
            throw new MarunthagamException(HttpStatus.UNAUTHORIZED, "PLATFORM_MFA_FAILED", f.getMessage());
        }
        store.touchKey(key.id(), count, now);
        return c.userId();
    }

    @Transactional
    public RegistrationOptions registrationOptions(UUID userId, String email, String fullName) {
        requireConfigured();
        List<KeyMaterial> have = store.keyMaterial(userId);
        if (have.size() >= MAX_KEYS) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_KEY_LIMIT", "You can register up to " + MAX_KEYS + " keys.");
        }
        UUID id = Uuids.v7();
        byte[] challenge = newChallenge(id, userId, "REGISTER", clock.instant());
        Map<String, Object> pk = new LinkedHashMap<>();
        pk.put("challenge", WebAuthn.b64(challenge));
        pk.put("rp", Map.of("id", props.rpId(), "name", props.rpName()));
        pk.put("user", Map.of("id", WebAuthn.b64(userId.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                "name", email, "displayName", fullName));
        pk.put("pubKeyCredParams", List.of(Map.of("type", "public-key", "alg", WebAuthn.ALG_ES256)));
        pk.put("timeout", challengeSeconds() * 1000L);
        pk.put("attestation", "none");
        List<Map<String, String>> exclude = new ArrayList<>();
        for (KeyMaterial k : have) {
            exclude.add(Map.of("type", "public-key", "id", WebAuthn.b64(k.credentialId())));
        }
        pk.put("excludeCredentials", exclude);
        pk.put("authenticatorSelection", Map.of("authenticatorAttachment", "cross-platform", "residentKey", "discouraged",
                "userVerification", "discouraged"));
        return new RegistrationOptions(id, pk);
    }

    @Transactional
    public PrivilegedStore.Key register(UUID userId, UUID challengeId, String label, String clientData, String attestationObject) {
        requireConfigured();
        Instant now = clock.instant();
        Challenge c = store.challenge(challengeId).filter(x -> x.kind().equals("REGISTER") && x.userId().equals(userId))
                .orElseThrow(WebAuthnService::invalid);
        if (c.usedAt() != null || !c.expiresAt().isAfter(now) || !store.useChallenge(c.id(), now)) {
            throw invalid();
        }
        WebAuthn.NewCredential cred;
        try {
            cred = WebAuthn.register(clientData, attestationObject, c.challenge(), props.rpId(), Set.copyOf(props.origins()));
        } catch (WebAuthn.Failure f) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_KEY_REJECTED", f.getMessage());
        }
        if (store.credentialExists(cred.credentialId())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_KEY_EXISTS", "This key is already registered.");
        }
        if (store.keyMaterial(userId).size() >= MAX_KEYS) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_KEY_LIMIT", "You can register up to " + MAX_KEYS + " keys.");
        }
        UUID id = Uuids.v7();
        store.insertKey(id, userId, cred.credentialId(), cred.publicKey(), cred.signCount(), label.strip(), now);
        changes.logChange(userId, "SECURITY_KEY_ADD", id.toString(), "Registered a hardware key: " + label.strip(), now);
        return store.key(id).orElseThrow();
    }

    private static MarunthagamException invalid() {
        return new MarunthagamException(HttpStatus.UNAUTHORIZED, "PLATFORM_MFA_FAILED",
                "The key check expired or did not match. Sign in again.");
    }
}

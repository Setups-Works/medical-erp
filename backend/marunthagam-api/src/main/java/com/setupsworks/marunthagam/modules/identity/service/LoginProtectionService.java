package com.setupsworks.marunthagam.modules.identity.service;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.WebAuthn;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.api.LoginAccount;
import com.setupsworks.marunthagam.modules.identity.api.LoginProtection;
import com.setupsworks.marunthagam.modules.identity.api.PermissionHolders;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.identity.repository.TenantSecurityStore;
import com.setupsworks.marunthagam.modules.identity.repository.TenantSecurityStore.Policy;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Login protection (SEC-13). Every sign-in notes the device (a hash of the browser's identity) and the network (the IP prefix: the first three parts of an IPv4 address, the first four groups of an IPv6 one;
 * there is no geo-IP database, so "location" means network). After a person's first sign-in a device or network not seen before is a risky event: it is logged, the person is told by notice and email and the
 * business's security people get a notice (each switchable in the policy). When the business also switched the step-up on and the person has a passkey, the sign-in must answer a passkey challenge before any
 * token is issued. A person without a passkey is only alerted, never locked out. Runs inside the sign-in's transaction, which keeps these rows even when the sign-in is refused.
 */
@Service
class LoginProtectionService implements LoginProtection {

    private static final Logger log = LoggerFactory.getLogger(LoginProtectionService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TenantSecurityStore store;
    private final IdentityWebAuthnProperties props;
    private final AppUserRepository users;
    private final PermissionHolders holders;
    private final InAppNotifier notifier;
    private final EmailSender email;
    private final Clock clock;
    private final TenantSecurityPolicyService policies;

    LoginProtectionService(TenantSecurityStore store, IdentityWebAuthnProperties props, AppUserRepository users, PermissionHolders holders, InAppNotifier notifier, EmailSender email, Clock clock, TenantSecurityPolicyService policies) {
        this.policies = policies;
        this.store = store;
        this.props = props;
        this.users = users;
        this.holders = holders;
        this.notifier = notifier;
        this.email = email;
        this.clock = clock;
    }

    @Override
    public StepUp assess(LoginAccount account, String ip, String userAgent) {
        UUID tenantId = account.tenantId();
        UUID userId = account.userId();
        Instant now = clock.instant();
        String device = deviceLabel(userAgent);
        String network = network(ip);
        boolean first = !store.hasSeenAnything(userId);
        String fp = fingerprint(userAgent);
        boolean newDevice = !store.seen(userId, "DEVICE", fp);
        boolean newNetwork = network != null && !store.seen(userId, "NETWORK", network);
        // A role the business made passkey-only signs in with its passkey every time (PLT-35), not only on a new device.
        boolean mandatory = props.configured() && policies.passkeyRequired(tenantId, account.roles()) && !store.passkeys(tenantId, userId).isEmpty();
        if (!mandatory && (first || (!newDevice && !newNetwork))) {
            remember(tenantId, userId, fp, device, network, now);
            return null;
        }
        Policy policy = store.policy(tenantId).orElse(new Policy(true, true, false, 0));
        if (newDevice) {
            store.insertEvent(tenantId, userId, "NEW_DEVICE", network, device, null, now);
            if (policy.alertNewDevice()) {
                alert(account, "NEW_DEVICE", "New device signed in", account.fullName() + " signed in from a device not used before: " + device + ".");
            }
        }
        if (newNetwork) {
            store.insertEvent(tenantId, userId, "NEW_NETWORK", network, device, null, now);
            if (policy.alertNewNetwork()) {
                alert(account, "NEW_NETWORK", "Sign-in from a new network", account.fullName() + " signed in from a network not used before (" + network + ").");
            }
        }
        var keys = (mandatory || policy.stepUpRisky()) && props.configured() ? store.passkeys(tenantId, userId) : java.util.List.<TenantSecurityStore.Passkey>of();
        if (keys.isEmpty()) {
            remember(tenantId, userId, fp, device, network, now);
            return null;
        }
        UUID id = Uuids.v7();
        byte[] challenge = new byte[32];
        RANDOM.nextBytes(challenge);
        // The device and network are remembered only once the passkey answers: an attempt that fails must not make them known.
        store.insertChallenge(tenantId, id, userId, "STEP_UP", challenge, now.plus(Duration.ofSeconds(props.challengeSeconds())), fp, device, network);
        store.insertEvent(tenantId, userId, "STEP_UP_ASKED", network, device, null, now);
        return new StepUp(id, WebAuthn.b64(challenge), props.rpId(), keys.stream().map(k -> WebAuthn.b64(k.credentialId())).toList(), props.challengeSeconds());
    }

    @Override
    public LoginAccount verifyStepUp(UUID challengeId, String credentialId, String clientData, String authenticatorData, String signature) {
        Instant now = clock.instant();
        var c = store.challenge(challengeId).filter(x -> x.kind().equals("STEP_UP")).orElseThrow(LoginProtectionService::failed);
        if (c.usedAt() != null || !c.expiresAt().isAfter(now) || !store.useChallenge(c.id(), now)) {
            throw failed();
        }
        byte[] id;
        try {
            id = WebAuthn.fromB64(credentialId);
        } catch (WebAuthn.Failure f) {
            throw failed(c.tenantId(), c.userId());
        }
        var key = store.passkeys(c.tenantId(), c.userId()).stream().filter(k -> java.util.Arrays.equals(k.credentialId(), id)).findFirst().orElseThrow(() -> failed(c.tenantId(), c.userId()));
        long count;
        try {
            count = WebAuthn.assertion(clientData, authenticatorData, signature, c.challenge(), props.rpId(), Set.copyOf(props.origins()), key.publicKey(), key.signCount());
        } catch (WebAuthn.Failure f) {
            store.insertEvent(c.tenantId(), c.userId(), "STEP_UP_FAILED", null, null, f.getMessage(), now);
            throw new MarunthagamException(HttpStatus.UNAUTHORIZED, "AUTH_STEP_UP_FAILED", f.getMessage());
        }
        AppUser user = users.findById(c.userId()).filter(u -> u.getStatus() == AppUser.Status.ACTIVE).orElseThrow(LoginProtectionService::failed);
        store.touchPasskey(key.id(), count, now);
        remember(c.tenantId(), c.userId(), c.deviceFp(), c.deviceLabel(), c.network(), now);
        store.insertEvent(c.tenantId(), c.userId(), "STEP_UP_PASSED", null, null, key.label(), now);
        return CredentialService.toAccount(user);
    }

    private void remember(UUID tenantId, UUID userId, String fp, String device, String network, Instant now) {
        if (fp != null) {
            store.markSeen(tenantId, userId, "DEVICE", fp, device, now);
        }
        if (network != null) {
            store.markSeen(tenantId, userId, "NETWORK", network, network, now);
        }
    }

    @Override
    public int idleMinutes(UUID tenantId) {
        return policies.limits(tenantId).idleMinutes();
    }

    @Override
    public void enforceSessionLimits(UUID tenantId, Instant startedAt, Instant lastUsedAt) {
        var limits = policies.limits(tenantId);
        Instant now = clock.instant();
        if (limits.idleMinutes() > 0 && lastUsedAt != null && lastUsedAt.plus(Duration.ofMinutes(limits.idleMinutes())).isBefore(now)) {
            throw new MarunthagamException(HttpStatus.UNAUTHORIZED, "AUTH_SESSION_IDLE", "You were signed out after being away for a while. Please sign in again.");
        }
        if (limits.sessionMaxHours() > 0 && startedAt != null && startedAt.plus(Duration.ofHours(limits.sessionMaxHours())).isBefore(now)) {
            throw new MarunthagamException(HttpStatus.UNAUTHORIZED, "AUTH_SESSION_TOO_LONG", "Your session reached the time limit your business set. Please sign in again.");
        }
    }

    // ---------------------------------------------------------------- alerts

    private void alert(LoginAccount account, String kind, String title, String body) {
        try {
            TenantContext.callAs(account.tenantId(), account.userId(), () -> {
                notifier.notify(account.userId(), new InAppNotifier.Notice(kind, InAppNotifier.Severity.WARNING, title, body, null));
                for (UUID admin : holders.activeUserIds(account.tenantId(), "security.centre.view")) {
                    if (!admin.equals(account.userId())) {
                        notifier.notify(admin, new InAppNotifier.Notice(kind, InAppNotifier.Severity.WARNING, title, body, "/admin/security-center"));
                    }
                }
                return null;
            });
            if (email.enabled() && account.email() != null) {
                email.send(new EmailSender.OutgoingEmail(account.email(), title, body + "\n\nIf this was not you, change your password and tell the business owner.")
                        .using("SECURITY_ALERT", EmailSender.values("title", title, "message", body)));
            }
        } catch (RuntimeException e) {
            // An alert that cannot go must never stop a sign-in.
            log.warn("security alert {} for user {} not delivered", kind, account.userId(), e);
        }
    }

    // ---------------------------------------------------------------- what identifies a device and a network

    static String fingerprint(String userAgent) {
        try {
            String normal = userAgent == null ? "" : userAgent.trim().toLowerCase(Locale.ROOT);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normal.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A short, readable name of the browser or app: its identity text cut to 200 characters. */
    static String deviceLabel(String userAgent) {
        String ua = userAgent == null || userAgent.isBlank() ? "Unknown device" : userAgent.trim();
        return ua.length() > 200 ? ua.substring(0, 200) : ua;
    }

    /** The first three parts of an IPv4 address (a /24), the first four groups of an IPv6 address (a /64); null when unknown or not an address. */
    static String network(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }
        try {
            byte[] b = InetAddress.getByName(ip.trim()).getAddress();
            if (b.length == 4) {
                return (b[0] & 0xFF) + "." + (b[1] & 0xFF) + "." + (b[2] & 0xFF) + ".0/24";
            }
            return String.format("%02x%02x:%02x%02x:%02x%02x:%02x%02x::/64", b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7]);
        } catch (java.net.UnknownHostException | RuntimeException e) {
            return null;
        }
    }

    private static MarunthagamException failed() {
        return new MarunthagamException(HttpStatus.UNAUTHORIZED, "AUTH_STEP_UP_FAILED", "The passkey check expired or did not match. Sign in again.");
    }

    private MarunthagamException failed(UUID tenantId, UUID userId) {
        store.insertEvent(tenantId, userId, "STEP_UP_FAILED", null, null, "Unknown passkey", clock.instant());
        return failed();
    }
}

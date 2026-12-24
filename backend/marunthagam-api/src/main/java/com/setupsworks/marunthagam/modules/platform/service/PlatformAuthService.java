package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.platform.domain.PlatformUser;
import com.setupsworks.marunthagam.modules.platform.repository.PlatformUserRepository;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore;
import com.setupsworks.marunthagam.modules.platform.domain.LogRedactor;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.security.JwtTokenService;
import com.setupsworks.marunthagam.security.SecuritySignal;
import org.springframework.context.ApplicationEventPublisher;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Marunthagam staff sign-in (ADR-0020): email + password, lockout after repeated failures, a short platform-only token. */
@Service
public class PlatformAuthService {

    private static final Logger log = LoggerFactory.getLogger(PlatformAuthService.class);

    public record Staff(UUID id, String email, String fullName, List<String> permissions) {
    }

    /**
     * The outcome of a password check. Exactly one of: a token (signed in); {@code mfa} (touch a hardware key, then
     * call {@link #completeMfa}); {@code enrolmentRequired} with a token that carries no rights, only enough to
     * register a key.
     */
    public record Session(JwtTokenService.AccessToken token, Staff staff, boolean enrolmentRequired,
            WebAuthnService.SignInChallenge mfa) {

        public Session(JwtTokenService.AccessToken token, Staff staff) {
            this(token, staff, false, null);
        }
    }

    private final PlatformUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;
    private final PlatformProperties properties;
    private final Clock clock;
    private final PrivilegedStore privileged;
    private final WebAuthnService webauthn;
    private final SecurityStore security;
    private final ReleaseStore changes;
    private final ApplicationEventPublisher events;
    /** Checked for unknown emails so the response time doesn't reveal which staff accounts exist. */
    private final String dummyHash;

    PlatformAuthService(PlatformUserRepository users, PasswordEncoder passwordEncoder, JwtTokenService tokens,
            PlatformProperties properties, Clock clock, PrivilegedStore privileged, WebAuthnService webauthn,
            SecurityStore security, ReleaseStore changes, ApplicationEventPublisher events) {
        this.privileged = privileged;
        this.webauthn = webauthn;
        this.security = security;
        this.changes = changes;
        this.events = events;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /** Runs under the system bypass (the caller isn't signed in yet); see the controller. */
    @Transactional(noRollbackFor = MarunthagamException.class)
    public Session login(String email, String password) {
        Instant now = clock.instant();
        PlatformUser user = users.lockByEmail(PlatformUser.normalizeEmail(email)).orElse(null);
        if (user == null) {
            passwordEncoder.matches(password, dummyHash);
            throw invalid();
        }
        if (user.isLocked(now)) {
            throw new MarunthagamException(HttpStatus.LOCKED, "PLATFORM_LOCKED",
                    "Too many wrong passwords. Try again later.");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            user.recordFailedLogin(now, properties.maxFailedAttempts(), properties.lockDuration());
            log.warn("Failed platform sign-in for staff {}", user.getId());
            throw invalid();
        }
        if (!user.isActive()) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PLATFORM_ACCOUNT_DISABLED",
                    "This account is switched off.");
        }
        // The emergency account never signs in the normal way, and says nothing that would tell it apart.
        if (privileged.breakGlass(user.getId())) {
            passwordEncoder.matches(password, dummyHash);
            throw invalid();
        }
        user.recordSuccessfulLogin(now);
        List<String> permissions = users.permissionsOf(user.getId());
        Staff staff = new Staff(user.getId(), user.getEmail(), user.getFullName(), permissions);
        List<PrivilegedStore.KeyMaterial> keys = privileged.keyMaterial(user.getId());
        if (!keys.isEmpty()) {
            log.info("Platform password accepted for staff {}; waiting for the hardware key", user.getId());
            return new Session(null, staff, false, webauthn.signInChallenge(user.getId(), keys));
        }
        boolean keysRequired = privileged.setting("mfa_required").map(x -> x.value() == 1).orElse(false);
        log.info("Platform sign-in by staff {}", user.getId());
        if (keysRequired) {
            // No key yet: a token with no rights, enough to register one (the console shows only that step).
            Staff bare = new Staff(user.getId(), user.getEmail(), user.getFullName(), List.of());
            return new Session(tokens.issuePlatform(user.getId(), user.getEmail(), List.of(), properties.accessTokenTtl()),
                    bare, true, null);
        }
        return new Session(tokens.issuePlatform(user.getId(), user.getEmail(), permissions,
                properties.accessTokenTtl()), staff);
    }

    /** Second step: the hardware key's answer. Runs under the system bypass, like {@link #login}. */
    @Transactional(noRollbackFor = MarunthagamException.class)
    public Session completeMfa(java.util.UUID challengeId, String credentialId, String clientData, String authenticatorData,
            String signature) {
        java.util.UUID userId = webauthn.verifySignIn(challengeId, credentialId, clientData, authenticatorData, signature);
        PlatformUser user = users.findById(userId).filter(PlatformUser::isActive).orElseThrow(PlatformAuthService::invalid);
        List<String> permissions = users.permissionsOf(user.getId());
        log.info("Platform sign-in by staff {} with a hardware key", user.getId());
        Staff staff = new Staff(user.getId(), user.getEmail(), user.getFullName(), permissions);
        return new Session(tokens.issuePlatform(user.getId(), user.getEmail(), permissions, properties.accessTokenTtl(),
                List.of("pwd", "hwk"), false), staff);
    }

    /**
     * The emergency account (SEC-06). Needs the sealed password and a reason, gives every right for a short time, and
     * every use writes a break-glass event, a CRITICAL alert, a security event and a warning in the log.
     */
    @Transactional(noRollbackFor = MarunthagamException.class)
    public Session breakGlass(String email, String password, String reason, String ip) {
        Instant now = clock.instant();
        PlatformUser user = users.findByEmail(PlatformUser.normalizeEmail(email)).orElse(null);
        if (user == null || !privileged.breakGlass(user.getId())) {
            passwordEncoder.matches(password, dummyHash);
            throw invalid();
        }
        if (user.isLocked(now)) {
            throw new MarunthagamException(HttpStatus.LOCKED, "PLATFORM_LOCKED", "Too many wrong passwords. Try again later.");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            user.recordFailedLogin(now, properties.maxFailedAttempts(), properties.lockDuration());
            events.publishEvent(new SecuritySignal(SecuritySignal.LOGIN_FAILED, null, user.getId(), ip, "break-glass password"));
            throw invalid();
        }
        if (!user.isActive()) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PLATFORM_ACCOUNT_DISABLED", "This account is switched off.");
        }
        String why = reason == null ? "" : reason.strip();
        if (why.length() < 10 || why.length() > 300 || why.chars().anyMatch(Character::isISOControl)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_REASON_INVALID", "Give a reason of 10 to 300 characters.");
        }
        user.recordSuccessfulLogin(now);
        int minutes = privileged.setting("break_glass_minutes").map(x -> x.value()).orElse(30);
        java.time.Duration ttl = java.time.Duration.ofMinutes(minutes);
        String shownIp = ip == null ? null : LogRedactor.redact(ip, 45);
        privileged.insertBreakGlass(Uuids.v7(), user.getId(), now, shownIp, why, now.plus(ttl));
        String detail = "Break-glass account " + user.getFullName() + " signed in: " + LogRedactor.redact(why, 200);
        security.insertAlert(Uuids.v7(), "BREAK_GLASS", "CRITICAL", now, user.getId().toString(), null, 1, detail);
        events.publishEvent(new SecuritySignal("BREAK_GLASS", null, user.getId(), shownIp, "break-glass sign-in"));
        changes.logChange(user.getId(), "BREAK_GLASS", user.getId().toString(), "Break-glass sign-in: " + LogRedactor.redact(why, 200), now);
        log.warn("BREAK-GLASS sign-in by staff {} from {} for {} minutes", user.getId(), shownIp, minutes);
        List<String> permissions = privileged.allPermissionCodes();
        Staff staff = new Staff(user.getId(), user.getEmail(), user.getFullName(), permissions);
        return new Session(tokens.issuePlatform(user.getId(), user.getEmail(), permissions, ttl, List.of("pwd"), true), staff);
    }

    @Transactional(readOnly = true)
    public Staff me(UUID id, List<String> permissions) {
        PlatformUser user = users.findById(id).filter(PlatformUser::isActive)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED, "COMMON_UNAUTHENTICATED",
                        "Please sign in."));
        return new Staff(user.getId(), user.getEmail(), user.getFullName(), permissions);
    }

    private static MarunthagamException invalid() {
        return new MarunthagamException(HttpStatus.UNAUTHORIZED, "PLATFORM_INVALID_CREDENTIALS",
                "Email or password is wrong.");
    }
}

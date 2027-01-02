package com.setupsworks.marunthagam.modules.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.auth.domain.RefreshToken;
import com.setupsworks.marunthagam.modules.auth.domain.SessionChannel;
import com.setupsworks.marunthagam.modules.auth.repository.RefreshTokenRepository;
import com.setupsworks.marunthagam.modules.identity.api.CounterPins;
import com.setupsworks.marunthagam.modules.identity.api.CredentialCheck;
import com.setupsworks.marunthagam.modules.identity.api.LoginAccount;
import com.setupsworks.marunthagam.modules.identity.api.LoginProtection;
import com.setupsworks.marunthagam.modules.notification.api.PushPhones;
import com.setupsworks.marunthagam.security.JwtTokenService;
import com.setupsworks.marunthagam.security.JwtTokenService.AccessToken;

import com.setupsworks.marunthagam.security.SecuritySignal;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login, refresh-token rotation and logout. Failed logins and refresh-token reuse must be saved
 * even though the call ends in an error, hence {@code noRollbackFor = MarunthagamException.class}.
 */
@Service
@Transactional(noRollbackFor = MarunthagamException.class)
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CredentialCheck credentials;
    private final RefreshTokenRepository refreshTokens;
    private final JwtTokenService jwtTokenService;
    private final AuthProperties properties;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final LoginProtection protection;
    private final SsoPolicy sso;
    private final CounterPins pins;
    private final CounterSwitchService counter;
    private final PushPhones phones;

    public AuthService(CredentialCheck credentials, RefreshTokenRepository refreshTokens,
            JwtTokenService jwtTokenService, AuthProperties properties, AuditRecorder audit, Clock clock,
            ApplicationEventPublisher events, LoginProtection protection, SsoPolicy sso, CounterPins pins, CounterSwitchService counter, PushPhones phones) {
        this.phones = phones;
        this.pins = pins;
        this.counter = counter;
        this.sso = sso;
        this.protection = protection;
        this.audit = audit;
        this.events = events;
        this.credentials = credentials;
        this.refreshTokens = refreshTokens;
        this.jwtTokenService = jwtTokenService;
        this.properties = properties;
        this.clock = clock;
    }

    public AuthResult login(String identifier, String password, ClientInfo client) {
        LoginAccount account = switch (credentials.check(identifier, password)) {
            case CredentialCheck.Result.Ok ok -> ok.account();
            case CredentialCheck.Result.InvalidCredentials ignored -> {
                signalLoginFailure(client, "Wrong credentials");
                throw new MarunthagamException(HttpStatus.UNAUTHORIZED, "AUTH_INVALID_CREDENTIALS",
                        "Email, mobile or password is wrong.");
            }
            case CredentialCheck.Result.Locked ignored -> {
                signalLoginFailure(client, "Account locked after failed attempts");
                throw new MarunthagamException(HttpStatus.LOCKED, "AUTH_LOCKED", "Too many failed attempts. Try again later.");
            }
            case CredentialCheck.Result.Disabled ignored -> throw new MarunthagamException(
                    HttpStatus.FORBIDDEN, "AUTH_ACCOUNT_DISABLED", "This account is disabled.");
        };
        if (!sso.passwordAllowed(account)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "AUTH_SSO_REQUIRED", "Your business uses single sign-on. Use the sign-in link your business gave you.");
        }
        // Login protection (SEC-13): the device and network are noted, a new one is alerted, and when the business asks for it a risky sign-in must answer a passkey first (no token until then).
        LoginProtection.StepUp stepUp = protection.assess(account, client == null ? null : client.ip(), client == null ? null : client.userAgent());
        if (stepUp != null) {
            throw new MarunthagamException(HttpStatus.UNAUTHORIZED, "AUTH_STEP_UP_REQUIRED", "Confirm it is you with your passkey.")
                    .setProperty("challengeId", stepUp.challengeId().toString()).setProperty("challenge", stepUp.challenge()).setProperty("rpId", stepUp.rpId())
                    .setProperty("credentialIds", stepUp.credentialIds()).setProperty("timeoutSeconds", stepUp.timeoutSeconds());
        }
        audit.record(AuditEvent.of(AuditAction.SIGN_IN, AuditEntity.USER, account.userId(),
                account.fullName() + " signed in").by(account.tenantId(), account.userId()));
        return issueTokens(account, Uuids.v7(), client, clock.instant());
    }

    /** The second step of a risky sign-in: the passkey's answer to the challenge the sign-in sent. Issues the tokens on success. */
    public AuthResult stepUp(UUID challengeId, String credentialId, String clientData, String authenticatorData, String signature, ClientInfo client) {
        LoginAccount account = protection.verifyStepUp(challengeId, credentialId, clientData, authenticatorData, signature);
        audit.record(AuditEvent.of(AuditAction.SIGN_IN, AuditEntity.USER, account.userId(),
                account.fullName() + " signed in with a passkey").by(account.tenantId(), account.userId()));
        return issueTokens(account, Uuids.v7(), client, clock.instant());
    }

    /**
     * Fast user switch at the counter (PLT-10): someone already signed in on a registered counter computer hands it to a colleague of the same business, who proves their counter PIN. The colleague gets a
     * session exactly as from sign-in, and the session this computer held before is ended.
     */
    public AuthResult switchUser(UUID actingUserId, UUID targetUserId, String pin, String deviceId, String currentRefreshToken, ClientInfo client) {
        counter.requireDevice(deviceId);
        UUID tenantId = TenantContext.requireTenantId();
        LoginAccount acting = credentials.findSignInAllowed(actingUserId).filter(a -> a.tenantId().equals(tenantId)).orElseThrow(AuthService::invalidRefresh);
        // Never 401 here: the client would renew the session and try the same PIN again.
        LoginAccount account = switch (pins.verify(targetUserId, pin)) {
            case CounterPins.Result.Ok ok -> ok.account();
            case CounterPins.Result.Invalid ignored -> {
                signalLoginFailure(client, "Wrong counter PIN");
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "AUTH_PIN_INVALID", "That PIN is wrong.");
            }
            case CounterPins.Result.Locked ignored -> {
                signalLoginFailure(client, "Counter PIN locked after failed attempts");
                throw new MarunthagamException(HttpStatus.LOCKED, "AUTH_PIN_LOCKED", "Too many wrong PINs. Try again later, or sign in with the password.");
            }
            case CounterPins.Result.Disabled ignored -> throw new MarunthagamException(HttpStatus.FORBIDDEN, "AUTH_ACCOUNT_DISABLED", "This account is disabled.");
            case CounterPins.Result.NotAllowed ignored -> throw pinNotAllowed();
        };
        if (!sso.passwordAllowed(account)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "AUTH_SSO_REQUIRED", "Your business uses single sign-on. Use the sign-in link your business gave you.");
        }
        if (protection.assess(account, client.ip(), client.userAgent()) != null) {
            throw pinNotAllowed();
        }
        // Holding the cookie is what signing out needs, too: it ends the session this computer had.
        logout(currentRefreshToken);
        audit.record(AuditEvent.of(AuditAction.SIGN_IN, AuditEntity.USER, account.userId(),
                account.fullName() + " signed in with the counter PIN (computer was signed in as " + acting.fullName() + ")").by(account.tenantId(), account.userId()));
        return issueTokens(account, Uuids.v7(), client, clock.instant());
    }

    private static MarunthagamException pinNotAllowed() {
        return new MarunthagamException(HttpStatus.FORBIDDEN, "AUTH_PIN_NOT_ALLOWED", "This account signs in with a password and passkey, not a counter PIN.");
    }

    /** Tells the security rules (SEC-07). Never carries the identifier or password the person typed. */
    private void signalLoginFailure(ClientInfo client, String why) {
        events.publishEvent(new SecuritySignal(SecuritySignal.LOGIN_FAILED, null, null,
                client == null ? null : client.ip(), why));
    }

    /** Signs in an account that was just created and checked elsewhere (sign-up): new session family. */
    public AuthResult startSession(LoginAccount account, ClientInfo client) {
        return issueTokens(account, Uuids.v7(), client, clock.instant());
    }

    public AuthResult refresh(String rawRefreshToken, ClientInfo client) {
        Instant now = clock.instant();
        RefreshToken current = refreshTokens.findByTokenHash(hash(rawRefreshToken))
                .orElseThrow(AuthService::invalidRefresh);
        if (current.isRevoked()) {
            // A rotated token came back: assume it was stolen and end every session from that login.
            refreshTokens.revokeFamily(current.getFamilyId(), now);
            log.warn("Refresh token reuse detected for user {}; family {} revoked",
                    current.getUserId(), current.getFamilyId());
            events.publishEvent(new SecuritySignal(SecuritySignal.TOKEN_REUSE, null, current.getUserId(),
                    client == null ? null : client.ip(), "A rotated refresh token was presented again"));
            throw new MarunthagamException(HttpStatus.UNAUTHORIZED, "AUTH_REFRESH_REUSED",
                    "Session expired. Please sign in again.");
        }
        // A phone's token in a browser's cookie, or the other way round, is not how it was given out.
        if (current.isExpired(now) || current.getChannel() != client.channel()) {
            throw invalidRefresh();
        }
        LoginAccount account = credentials.findSignInAllowed(current.getUserId()).orElse(null);
        if (account == null) {
            refreshTokens.revokeFamily(current.getFamilyId(), now);
            throw invalidRefresh();
        }
        try {
            // The business's idle and total session limits (PLT-35).
            protection.enforceSessionLimits(account.tenantId(), refreshTokens.startedAt(current.getFamilyId()), current.getCreatedAt());
        } catch (MarunthagamException e) {
            refreshTokens.revokeFamily(current.getFamilyId(), now);
            throw e;
        }
        AuthResult result = issueTokens(account, current.getFamilyId(), client, now);
        current.rotateTo(result.refreshTokenId(), now);
        return result;
    }

    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokens.findByTokenHash(hash(rawRefreshToken))
                .ifPresent(token -> {
                    refreshTokens.revokeFamily(token.getFamilyId(), clock.instant());
                    phones.sessionEnded(token.getFamilyId());
                });
    }

    /** PLT-08 "logout all devices": every session family of the user ends; other users are untouched. */
    public void logoutAll(UUID userId) {
        int revoked = refreshTokens.revokeAllForUser(userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.SIGN_OUT_ALL, AuditEntity.USER, userId,
                "Signed out of all devices (" + revoked + " sessions)"));
        log.info("User {} signed out of all devices ({} sessions revoked)", userId, revoked);
    }

    /** A signed-in browser, desktop app or phone app of the person (PLT-11). */
    @io.swagger.v3.oas.annotations.media.Schema(name = "SignInSession")
    public record Session(UUID id, String device, String ip, java.time.Instant signedInAt, java.time.Instant lastUsedAt, boolean current) {
    }

    @Transactional(readOnly = true)
    public java.util.List<Session> sessions(UUID userId, UUID currentSession, String currentRefreshToken) {
        UUID current = currentSession != null ? currentSession : currentRefreshToken == null || currentRefreshToken.isBlank() ? null
                : refreshTokens.findByTokenHash(hash(currentRefreshToken)).map(RefreshToken::getFamilyId).orElse(null);
        return refreshTokens.findLive(userId, clock.instant()).stream()
                .map(t -> new Session(t.getFamilyId(), t.getUserAgent(), t.getCreatedByIp(),
                        refreshTokens.startedAt(t.getFamilyId()), t.getCreatedAt(), t.getFamilyId().equals(current)))
                .toList();
    }

    /** Signs one of the person's own sessions out; another person's (or tenant's) session is not found. */
    @Transactional
    public void endSession(UUID userId, UUID sessionId) {
        if (refreshTokens.revokeFamilyOfUser(sessionId, userId, clock.instant()) == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "AUTH_SESSION_NOT_FOUND", "That session is already signed out or isn't yours.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.USER, userId, "Signed out one session"));
    }

    /** Minutes without use after which this business wants a session to end (0 = no limit). */
    @Transactional(readOnly = true)
    public int idleMinutes(UUID tenantId) {
        return protection.idleMinutes(tenantId);
    }

    public Duration refreshTokenTtl() {
        return properties.refreshTokenTtl();
    }

    public boolean refreshCookieSecure() {
        return properties.refreshCookieSecure();
    }

    private AuthResult issueTokens(LoginAccount account, UUID familyId, ClientInfo client, Instant now) {
        List<String> roles = account.roles().stream().sorted().toList();
        AccessToken access = jwtTokenService.issue(account.userId(), account.tenantId(), account.email(), roles, familyId);

        String rawRefresh = newRawToken();
        Instant refreshExpiresAt = now.plus(properties.refreshTokenTtl());
        RefreshToken refresh = refreshTokens.save(new RefreshToken(account.userId(), account.tenantId(),
                hash(rawRefresh), familyId, refreshExpiresAt, now, client.ip(), client.userAgent(), client.channel()));

        return new AuthResult(access, rawRefresh, refresh.getId(), refreshExpiresAt, account);
    }

    private static String newRawToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static MarunthagamException invalidRefresh() {
        return new MarunthagamException(HttpStatus.UNAUTHORIZED, "AUTH_REFRESH_INVALID",
                "Session expired. Please sign in again.");
    }

    public record ClientInfo(String ip, String userAgent, SessionChannel channel) {

        public ClientInfo(String ip, String userAgent) {
            this(ip, userAgent, SessionChannel.WEB);
        }
    }

    public record AuthResult(AccessToken accessToken, String refreshToken, UUID refreshTokenId,
            Instant refreshExpiresAt, LoginAccount account) {
    }
}

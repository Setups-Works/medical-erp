package com.setupsworks.marunthagam.modules.auth.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

import com.nimbusds.jwt.JWTClaimsSet;
import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.auth.service.AuthService.ClientInfo;
import com.setupsworks.marunthagam.modules.identity.api.CredentialCheck;
import com.setupsworks.marunthagam.modules.identity.api.DirectoryUsers;
import com.setupsworks.marunthagam.modules.identity.api.LoginAccount;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * PLT-33: starts a sign-in at the business's identity provider and accepts its answer. A provider can only ever sign in (or create)
 * people of the business that set it up. No transaction is held while the provider is called.
 */
@Service
public class SsoFlowService {

    private static final Logger log = LoggerFactory.getLogger(SsoFlowService.class);

    /** Where to send the browser, and the value its cookie must bring back. */
    public record Start(String redirect, String state) {
    }

    /** A finished sign-in, or why it was refused. {@code loginKey} leads back to the business's sign-in page. */
    public record Finish(AuthService.AuthResult session, String errorCode, String loginKey) {
    }

    private record Attempt(UUID tenantId, String requestId, String nonce, String verifier) {
    }

    private final JdbcTemplate jdbc;
    private final SsoStore store;
    private final SsoProperties properties;
    private final OidcProtocol oidc;
    private final SamlProtocol saml;
    private final DirectoryUsers users;
    private final CredentialCheck credentials;
    private final AuthService auth;
    private final AuditRecorder audit;
    private final SensitiveFieldCipher cipher;
    private final Clock clock;

    SsoFlowService(JdbcTemplate jdbc, SsoStore store, SsoProperties properties, OidcProtocol oidc, SamlProtocol saml, DirectoryUsers users, CredentialCheck credentials,
            AuthService auth, AuditRecorder audit, SensitiveFieldCipher cipher, Clock clock) {
        this.jdbc = jdbc;
        this.store = store;
        this.properties = properties;
        this.oidc = oidc;
        this.saml = saml;
        this.users = users;
        this.credentials = credentials;
        this.auth = auth;
        this.audit = audit;
        this.cipher = cipher;
        this.clock = clock;
    }

    private SsoStore.Config enabled(String loginKey) {
        return TenantContext.callAsSystem(() -> store.byKey(loginKey)).filter(SsoStore.Config::enabled)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SSO_NOT_FOUND", "Single sign-on isn't set up for this link."));
    }

    private String api() {
        return properties.apiBase() + "/api/v1/auth/sso";
    }

    private String entityId(SsoStore.Config c) {
        return api() + "/saml/" + c.loginKey() + "/metadata";
    }

    private String acs(SsoStore.Config c) {
        return api() + "/saml/" + c.loginKey() + "/acs";
    }

    public String metadata(String loginKey) {
        SsoStore.Config c = enabled(loginKey);
        return saml.metadata(entityId(c), acs(c));
    }

    public Start start(String loginKey) {
        SsoStore.Config c = enabled(loginKey);
        String state = SsoStore.random(32);
        boolean isSaml = c.protocol().equals("SAML");
        String requestId = "_" + SsoStore.sha256(SsoStore.random(32)).substring(0, 40);
        String nonce = isSaml ? null : SsoStore.random(24);
        String verifier = isSaml ? null : SsoStore.random(48);
        String redirect;
        try {
            redirect = isSaml ? saml.requestUrl(c, entityId(c), acs(c), requestId, state, clock.instant())
                    : OidcProtocol.authorizationUrl(oidc.discover(c.issuer()), c.clientId(), api() + "/oidc/callback", state, nonce, verifier);
        } catch (SsoRejected e) {
            log.warn("single sign-on could not start for tenant {}: {}", c.tenantId(), e.getMessage());
            throw new MarunthagamException(HttpStatus.BAD_GATEWAY, "SSO_PROVIDER_ERROR", "The identity provider can't be reached right now.");
        }
        TenantContext.runAsSystem(() -> {
            jdbc.update("delete from sso_attempt where tenant_id = ? and expires_at < ?", c.tenantId(), Timestamp.from(clock.instant()));
            jdbc.update("insert into sso_attempt (state_hash, tenant_id, request_id, nonce, code_verifier, expires_at) values (?, ?, ?, ?, ?, ?)", SsoStore.sha256(state), c.tenantId(),
                    requestId, nonce, verifier, Timestamp.from(clock.instant().plus(properties.attemptTtl())));
        });
        return new Start(redirect, state);
    }

    /** Takes the attempt once: the state must be the one this browser started with and not used or expired. */
    private Attempt take(String state, String cookie) {
        if (state == null || cookie == null || !state.equals(cookie)) {
            return null;
        }
        return TenantContext.callAsSystem(() -> jdbc.query("delete from sso_attempt where state_hash = ? and expires_at > ? returning tenant_id, request_id, nonce, code_verifier",
                (rs, i) -> new Attempt(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)), SsoStore.sha256(state), Timestamp.from(clock.instant()))
                .stream().findFirst().orElse(null));
    }

    public Finish finishOidc(String code, String state, String cookie, ClientInfo client) {
        Attempt attempt = take(state, cookie);
        if (attempt == null) {
            return new Finish(null, "SSO_EXPIRED", null);
        }
        SsoStore.Config c = TenantContext.callAsSystem(() -> store.byTenant(attempt.tenantId())).filter(x -> x.enabled() && x.protocol().equals("OIDC")).orElse(null);
        if (c == null || code == null) {
            return new Finish(null, "SSO_RESPONSE_INVALID", c == null ? null : c.loginKey());
        }
        try {
            String secret = c.cipher() == null ? null
                    : TenantContext.callAs(c.tenantId(), null, () -> cipher.open(c.tenantId(), c.tenantId(), c.cipher(), c.nonce(), c.wrappedKey(), c.keyId()));
            JWTClaimsSet claims = oidc.exchange(c.issuer(), c.clientId(), secret, api() + "/oidc/callback", code, attempt.verifier(), attempt.nonce());
            // An address the provider says it has not verified proves nothing about who this is.
            if (Boolean.FALSE.equals(claims.getClaim("email_verified")) || "false".equals(claims.getClaim("email_verified"))) {
                throw new SsoRejected("SSO_NOT_ALLOWED", "the email is not verified at the provider");
            }
            Object email = claims.getClaim("email") != null ? claims.getClaim("email") : claims.getClaim("preferred_username");
            Object name = claims.getClaim("name");
            return signIn(c, email == null ? null : email.toString(), name == null ? null : name.toString(), client);
        } catch (SsoRejected e) {
            return refused(c, e);
        }
    }

    public Finish finishSaml(String loginKey, String samlResponse, String relayState, String cookie, ClientInfo client) {
        Attempt attempt = take(relayState, cookie);
        SsoStore.Config c = TenantContext.callAsSystem(() -> store.byKey(loginKey)).filter(x -> x.enabled() && x.protocol().equals("SAML")).orElse(null);
        if (c == null) {
            return new Finish(null, "SSO_RESPONSE_INVALID", null);
        }
        if (attempt == null || !attempt.tenantId().equals(c.tenantId()) || samlResponse == null) {
            return new Finish(null, "SSO_EXPIRED", c.loginKey());
        }
        try {
            return signIn(c, saml.email(c, entityId(c), acs(c), attempt.requestId(), relayState, samlResponse), null, client);
        } catch (SsoRejected e) {
            return refused(c, e);
        }
    }

    private Finish refused(SsoStore.Config c, SsoRejected e) {
        log.warn("single sign-on refused for tenant {}: {}", c.tenantId(), e.getMessage());
        return new Finish(null, e.code(), c.loginKey());
    }

    private Finish signIn(SsoStore.Config c, String emailAddress, String name, ClientInfo client) {
        if (emailAddress == null || !emailAddress.contains("@")) {
            throw new SsoRejected("SSO_NOT_ALLOWED", "no email address in the answer");
        }
        String email = emailAddress.trim().toLowerCase(Locale.ROOT);
        LoginAccount account;
        try {
            account = TenantContext.callAs(c.tenantId(), null, () -> {
                var owner = users.emailOwner(email);
                if (owner.isPresent() && !owner.get().equals(c.tenantId())) {
                    throw new SsoRejected("SSO_NOT_ALLOWED", "the email belongs to another business");
                }
                if (owner.isEmpty()) {
                    String domain = email.substring(email.lastIndexOf('@') + 1);
                    if (!c.jit() || Arrays.stream(c.allowedDomains().split(",")).noneMatch(domain::equals)) {
                        throw new SsoRejected("SSO_NOT_ALLOWED", "no account and none may be created");
                    }
                    users.create(email, name, c.defaultRole());
                }
                return users.signInAccount(email).orElseThrow(() -> new SsoRejected("SSO_ACCOUNT_DISABLED", "the account is switched off"));
            });
        } catch (MarunthagamException e) {
            throw new SsoRejected(e.code(), e.getMessage());
        }
        LoginAccount allowed = TenantContext.callAsSystem(() -> credentials.findSignInAllowed(account.userId()))
                .orElseThrow(() -> new SsoRejected("SSO_ACCOUNT_DISABLED", "the account or business may not sign in"));
        AuthService.AuthResult session = TenantContext.callAsSystem(() -> {
            audit.record(AuditEvent.of(AuditAction.SIGN_IN, AuditEntity.USER, allowed.userId(), allowed.fullName() + " signed in with single sign-on")
                    .by(allowed.tenantId(), allowed.userId()));
            return auth.startSession(allowed, client);
        });
        return new Finish(session, null, c.loginKey());
    }
}

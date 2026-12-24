package com.setupsworks.marunthagam.modules.auth.service;

import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.DirectoryUsers;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** PLT-33 / PLT-34: the owner's set-up of single sign-on and the directory token. Every change is audited; secrets are never returned. */
@Service
@EnableConfigurationProperties(SsoProperties.class)
public class SsoAdminService {

    public static final String MANAGE = "security.sso.manage";

    @Schema(name = "SsoScimToken")
    public record ScimToken(String id, Instant createdAt, Instant lastUsedAt) {
    }

    @Schema(name = "SsoNewScimToken")
    public record NewScimToken(String id, String token) {
    }

    @Schema(name = "SsoSettings")
    public record View(boolean configured, String protocol, boolean enabled, boolean enforced, boolean justInTime, String defaultRole, List<String> allowedDomains,
            String oidcIssuer, String oidcClientId, boolean oidcSecretSet, String samlEntityId, String samlSsoUrl, String samlCertificate, Long version, String signInUrl,
            String oidcRedirectUrl, String samlAcsUrl, String samlSpEntityId, String scimBaseUrl, List<ScimToken> scimTokens) {
    }

    @Schema(name = "SsoSettingsRequest")
    public record Change(String protocol, boolean enabled, boolean enforced, boolean justInTime, String defaultRole, List<String> allowedDomains, String oidcIssuer,
            String oidcClientId, String oidcClientSecret, String samlEntityId, String samlSsoUrl, String samlCertificate) {
    }

    private final JdbcTemplate jdbc;
    private final SsoStore store;
    private final SsoProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final DirectoryUsers users;
    private final SensitiveFieldCipher cipher;
    private final Clock clock;

    SsoAdminService(JdbcTemplate jdbc, SsoStore store, SsoProperties properties, PermissionChecker permissions, AuditRecorder audit, DirectoryUsers users,
            SensitiveFieldCipher cipher, Clock clock) {
        this.jdbc = jdbc;
        this.store = store;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.users = users;
        this.cipher = cipher;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public View read() {
        permissions.require(MANAGE);
        return view(TenantContext.requireTenantId());
    }

    @Transactional
    public View save(Change c, Long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        SsoStore.Config current = store.byTenant(tenantId).orElse(null);
        if (current != null && (version == null || version != current.version())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SSO_SETTING_CHANGED", "Someone else changed these settings. Reload and try again.");
        }
        String protocol = c.protocol() == null ? "" : c.protocol().trim().toUpperCase(Locale.ROOT);
        if (!protocol.equals("OIDC") && !protocol.equals("SAML")) {
            throw invalid("protocol", "Choose OIDC or SAML.");
        }
        String issuer = null;
        String clientId = null;
        String entityId = null;
        String ssoUrl = null;
        String certificate = null;
        if (protocol.equals("OIDC")) {
            issuer = required("oidcIssuer", c.oidcIssuer(), 500, "Give the issuer address.");
            store.providerUrl(issuer);
            clientId = required("oidcClientId", c.oidcClientId(), 300, "Give the client id.");
        } else {
            entityId = required("samlEntityId", c.samlEntityId(), 500, "Give the provider's entity id.");
            ssoUrl = required("samlSsoUrl", c.samlSsoUrl(), 500, "Give the provider's sign-in address.");
            store.providerUrl(ssoUrl);
            certificate = required("samlCertificate", c.samlCertificate(), 8000, "Paste the provider's signing certificate.");
            certificate(certificate);
        }
        if (c.enforced() && !c.enabled()) {
            throw invalid("enforced", "Switch single sign-on on before enforcing it.");
        }
        List<String> domains = c.allowedDomains() == null ? List.of() : c.allowedDomains().stream().map(d -> d.trim().toLowerCase(Locale.ROOT)).filter(d -> !d.isEmpty()).distinct().toList();
        if (domains.size() > 50 || domains.stream().anyMatch(d -> !d.matches("[a-z0-9-]+(\\.[a-z0-9-]+)+") || d.length() > 253)) {
            throw invalid("allowedDomains", "Give email domains such as example.com.");
        }
        String role = c.defaultRole() == null || c.defaultRole().isBlank() ? null : c.defaultRole();
        if (role != null && !users.roleAllowed(role)) {
            throw invalid("defaultRole", "Choose a role that can be given to staff.");
        }
        if (c.justInTime() && (role == null || domains.isEmpty())) {
            throw invalid(role == null ? "defaultRole" : "allowedDomains", "Creating people at first sign-in needs a role and at least one email domain.");
        }
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                insert into sso_config (tenant_id, login_key, protocol, enabled, enforced, jit, default_role, allowed_domains, oidc_issuer, oidc_client_id,
                                        saml_entity_id, saml_sso_url, saml_certificate, created_at, updated_at, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (tenant_id) do update set protocol = excluded.protocol, enabled = excluded.enabled, enforced = excluded.enforced, jit = excluded.jit,
                    default_role = excluded.default_role, allowed_domains = excluded.allowed_domains, oidc_issuer = excluded.oidc_issuer, oidc_client_id = excluded.oidc_client_id,
                    saml_entity_id = excluded.saml_entity_id, saml_sso_url = excluded.saml_sso_url, saml_certificate = excluded.saml_certificate,
                    updated_at = excluded.updated_at, updated_by = excluded.updated_by, version = sso_config.version + 1""",
                tenantId, SsoStore.random(18), protocol, c.enabled(), c.enforced(), c.justInTime(), role, String.join(",", domains), issuer, clientId, entityId, ssoUrl, certificate, now, now, actor);
        if (!protocol.equals("OIDC")) {
            jdbc.update("update sso_config set secret_cipher = null, secret_nonce = null, secret_key = null, secret_key_id = null where tenant_id = ?", tenantId);
        } else if (c.oidcClientSecret() != null && !c.oidcClientSecret().isBlank()) {
            if (!cipher.ready()) {
                throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "SSO_VAULT_NOT_READY", "Secrets can't be stored until the server's encryption key is set up.");
            }
            if (c.oidcClientSecret().length() > 1000) {
                throw invalid("oidcClientSecret", "That secret is too long.");
            }
            var sealed = cipher.seal(tenantId, tenantId, c.oidcClientSecret().trim());
            jdbc.update("update sso_config set secret_cipher = ?, secret_nonce = ?, secret_key = ?, secret_key_id = ? where tenant_id = ?", sealed.ciphertext(), sealed.nonce(),
                    sealed.wrappedKey(), sealed.keyId(), tenantId);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SSO_SETTING, tenantId,
                protocol + " single sign-on " + (c.enabled() ? "on" : "off") + (c.enforced() ? ", enforced" : "") + (c.justInTime() ? ", creates people as " + role : "")));
        return view(tenantId);
    }

    @Transactional
    public NewScimToken createScimToken() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (store.byTenant(tenantId).isEmpty()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SSO_NOT_CONFIGURED", "Save the single sign-on settings first.");
        }
        UUID id = UUID.randomUUID();
        String token = "scim_" + SsoStore.random(32);
        jdbc.update("insert into scim_token (id, tenant_id, token_hash, created_at, created_by) values (?, ?, ?, ?, ?)", id, tenantId, SsoStore.sha256(token),
                Timestamp.from(clock.instant()), TenantContext.userId().orElseThrow());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SSO_SETTING, id, "Directory provisioning token created"));
        return new NewScimToken(id.toString(), token);
    }

    @Transactional
    public void revokeScimToken(UUID id) {
        permissions.require(MANAGE);
        if (jdbc.update("update scim_token set revoked_at = ? where tenant_id = ? and id = ? and revoked_at is null", Timestamp.from(clock.instant()), TenantContext.requireTenantId(), id) == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SSO_TOKEN_NOT_FOUND", "We couldn't find that token.");
        }
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.SSO_SETTING, id, "Directory provisioning token revoked"));
    }

    static X509Certificate certificate(String pem) {
        try {
            String text = pem.trim();
            if (!text.startsWith("-----BEGIN")) {
                text = "-----BEGIN CERTIFICATE-----\n" + text.replaceAll("\\s", "") + "\n-----END CERTIFICATE-----";
            }
            return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(new java.io.ByteArrayInputStream(text.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        } catch (CertificateException e) {
            throw invalid("samlCertificate", "That isn't a certificate.");
        }
    }

    private View view(UUID tenantId) {
        String api = properties.apiBase() + "/api/v1/auth/sso";
        List<ScimToken> tokens = jdbc.query("select id, created_at, last_used_at from scim_token where tenant_id = ? and revoked_at is null order by created_at desc",
                (rs, i) -> new ScimToken(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant()), tenantId);
        return store.byTenant(tenantId).map(c -> new View(true, c.protocol(), c.enabled(), c.enforced(), c.jit(), c.defaultRole(),
                Arrays.stream(c.allowedDomains().split(",")).filter(d -> !d.isEmpty()).toList(), c.issuer(), c.clientId(), c.cipher() != null, c.samlEntityId(), c.samlSsoUrl(),
                c.samlCertificate(), c.version(), properties.webBase() + "/login/?sso=" + c.loginKey(), api + "/oidc/callback", api + "/saml/" + c.loginKey() + "/acs",
                api + "/saml/" + c.loginKey() + "/metadata", properties.apiBase() + "/scim/v2", tokens))
                .orElseGet(() -> new View(false, "OIDC", false, false, false, null, List.of(), null, null, false, null, null, null, null, null, api + "/oidc/callback", null, null,
                        properties.apiBase() + "/scim/v2", tokens));
    }

    private static String required(String field, String value, int max, String message) {
        if (value == null || value.isBlank() || value.trim().length() > max) {
            throw invalid(field, message);
        }
        return value.trim();
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SSO_SETTING_INVALID", message).setProperty("field", field);
    }
}

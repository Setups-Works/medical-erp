package com.setupsworks.marunthagam.modules.auth.service;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** The single sign-on row of a business, and the small helpers both protocols share. Callers set the tenant context. */
@Component
class SsoStore {

    record Config(UUID tenantId, String loginKey, String protocol, boolean enabled, boolean enforced, boolean jit, String defaultRole, String allowedDomains, String issuer,
            String clientId, byte[] cipher, byte[] nonce, byte[] wrappedKey, String keyId, String samlEntityId, String samlSsoUrl, String samlCertificate, long version) {
    }

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String COLUMNS = "select tenant_id, login_key, protocol, enabled, enforced, jit, default_role, allowed_domains, oidc_issuer, oidc_client_id, secret_cipher, "
            + "secret_nonce, secret_key, secret_key_id, saml_entity_id, saml_sso_url, saml_certificate, version from sso_config ";

    private final JdbcTemplate jdbc;
    private final SsoProperties properties;

    SsoStore(JdbcTemplate jdbc, SsoProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    Optional<Config> byTenant(UUID tenantId) {
        return one(COLUMNS + "where tenant_id = ?", tenantId);
    }

    Optional<Config> byKey(String loginKey) {
        return one(COLUMNS + "where login_key = ?", loginKey);
    }

    private Optional<Config> one(String sql, Object argument) {
        return jdbc.query(sql, (rs, i) -> new Config(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getBoolean(5), rs.getBoolean(6),
                rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getBytes(11), rs.getBytes(12), rs.getBytes(13), rs.getString(14), rs.getString(15),
                rs.getString(16), rs.getString(17), rs.getLong(18)), argument).stream().findFirst();
    }

    static String random(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * An address a business typed, that the server or a browser will be sent to: https, a real host, and not inside a private network.
     */
    URI providerUrl(String text) {
        try {
            URI uri = URI.create(text == null ? "" : text.trim());
            if (uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null) {
                throw bad();
            }
            if (properties.allowInsecureProviders()) {
                return uri;
            }
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                throw bad();
            }
            for (InetAddress a : InetAddress.getAllByName(uri.getHost())) {
                byte[] b = a.getAddress();
                boolean uniqueLocal = b.length == 16 && (b[0] & 0xFE) == 0xFC;
                boolean carrier = b.length == 4 && (b[0] & 0xFF) == 100 && (b[1] & 0xFF) >= 64 && (b[1] & 0xFF) <= 127;
                if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress() || uniqueLocal || carrier) {
                    throw bad();
                }
            }
            return uri;
        } catch (IllegalArgumentException | UnknownHostException e) {
            throw bad();
        }
    }

    private static MarunthagamException bad() {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SSO_URL_INVALID", "Give a public https address.");
    }
}

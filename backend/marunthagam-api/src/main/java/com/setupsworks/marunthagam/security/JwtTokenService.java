package com.setupsworks.marunthagam.security;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/**
 * Issues short-lived ES256 access tokens. Claims: {@code sub} = user id, {@code tid} = tenant id,
 * {@code email}, {@code roles}. The tenant for every request comes from {@code tid}, never from the client.
 */
@Service
public class JwtTokenService {

    public static final String CLAIM_TENANT = "tid";
    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_EMAIL = "email";
    /** Present only on platform (Marunthagam staff) tokens, value {@link #REALM_PLATFORM} (ADR-0020). */
    public static final String CLAIM_REALM = "realm";
    public static final String REALM_PLATFORM = "platform";
    /** Platform tokens carry their permissions (short-lived, few staff); tenant tokens carry roles instead. */
    public static final String CLAIM_PERMISSIONS = "perms";
    /** How a platform token was proved (SEC-06): "pwd" for the password, "hwk" once a hardware key was touched. */
    public static final String CLAIM_AMR = "amr";
    /** True on a break-glass session (SEC-06): the emergency account, short-lived, every use alerted. */
    public static final String CLAIM_BREAK_GLASS = "bg";

    /** Present only on a support session token (PLT-15): the id of the owner's support access grant it rests on. */
    public static final String CLAIM_SUPPORT_GRANT = "support_grant";
    /** Display name of the staff member in a support session; the business sees it in what support did. */
    public static final String CLAIM_SUPPORT_NAME = "support_name";

    /** Present only on an API key's token (ADM-12): the key's id. The subject is the person who made the key. */
    public static final String CLAIM_API_CLIENT = "api_client";
    /** Name of the key; the audit log shows it beside the person. */
    public static final String CLAIM_API_CLIENT_NAME = "api_client_name";
    /** What the token may open, separated by spaces (RFC 6749). */
    public static final String CLAIM_SCOPE = "scope";

    /** The sign-in this token came from (the refresh token's family), so a phone's push address ends with it (MF-07). Not on every token. */
    public static final String CLAIM_SESSION = "sid";

    private final JwtEncoder encoder;
    private final JwtProperties properties;
    private final Clock clock;

    public JwtTokenService(JwtEncoder encoder, JwtProperties properties, Clock clock) {
        this.encoder = encoder;
        this.properties = properties;
        this.clock = clock;
    }

    public AccessToken issue(UUID userId, UUID tenantId, String email, Collection<String> roles) {
        return issue(userId, tenantId, email, roles, null);
    }

    public AccessToken issue(UUID userId, UUID tenantId, String email, Collection<String> roles, UUID sessionId) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.accessTokenTtl());
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .id(Uuids.v7().toString())
                .claim(CLAIM_TENANT, tenantId.toString())
                .claim(CLAIM_EMAIL, email)
                .claim(CLAIM_ROLES, List.copyOf(roles));
        if (sessionId != null) {
            claims.claim(CLAIM_SESSION, sessionId.toString());
        }
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.ES256).keyId(properties.keyId()).build();
        String value = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new AccessToken(value, expiresAt, properties.accessTokenTtl().toSeconds());
    }

    /**
     * A platform staff token (ADR-0020): no {@code tid} and no {@code roles}, so tenant endpoints can't use it, and
     * {@code realm=platform} so only /api/v1/platform/* accepts it. No refresh token: staff sign in again.
     */
    public AccessToken issuePlatform(UUID platformUserId, String email, Collection<String> permissions,
            java.time.Duration ttl) {
        return issuePlatform(platformUserId, email, permissions, ttl, List.of("pwd"), false);
    }

    /** As above, saying how the person proved who they are ({@code amr}) and whether this is a break-glass session. */
    public AccessToken issuePlatform(UUID platformUserId, String email, Collection<String> permissions,
            java.time.Duration ttl, List<String> amr, boolean breakGlass) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(ttl);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(platformUserId.toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .id(Uuids.v7().toString())
                .claim(CLAIM_REALM, REALM_PLATFORM)
                .claim(CLAIM_EMAIL, email)
                .claim(CLAIM_PERMISSIONS, List.copyOf(permissions))
                .claim(CLAIM_AMR, List.copyOf(amr))
                .claim(CLAIM_BREAK_GLASS, breakGlass)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.ES256).keyId(properties.keyId()).build();
        String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(value, expiresAt, ttl.toSeconds());
    }

    /**
     * A support session (PLT-15): a tenant-realm token for one business, subject = the Marunthagam staff member, no roles, with
     * the grant it rests on. It ends at {@code expiresAt} (the sooner of the session length and the grant's end). Every
     * call is checked against the grant and recorded, and only reads are allowed (security/SupportSessionFilter).
     */
    public AccessToken issueSupport(UUID platformUserId, UUID tenantId, String email, String staffName, UUID grantId,
            Instant expiresAt) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(platformUserId.toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .id(Uuids.v7().toString())
                .claim(CLAIM_TENANT, tenantId.toString())
                .claim(CLAIM_EMAIL, email)
                .claim(CLAIM_ROLES, List.of())
                .claim(CLAIM_SUPPORT_GRANT, grantId.toString())
                .claim(CLAIM_SUPPORT_NAME, staffName)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.ES256).keyId(properties.keyId()).build();
        String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(value, expiresAt, java.time.Duration.between(now, expiresAt).toSeconds());
    }

    /** A token for an API key (ADM-12): no roles, only scopes. {@code security.ApiClientFilter} checks every call it makes. */
    public AccessToken issueApiClient(UUID ownerId, UUID tenantId, UUID clientId, String name, Collection<String> scopes,
            java.time.Duration ttl) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(ttl);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(ownerId.toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .id(Uuids.v7().toString())
                .claim(CLAIM_TENANT, tenantId.toString())
                .claim(CLAIM_ROLES, List.of())
                .claim(CLAIM_API_CLIENT, clientId.toString())
                .claim(CLAIM_API_CLIENT_NAME, name)
                .claim(CLAIM_SCOPE, String.join(" ", scopes))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.ES256).keyId(properties.keyId()).build();
        String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(value, expiresAt, ttl.toSeconds());
    }

    public static boolean isApiClient(org.springframework.security.oauth2.jwt.Jwt jwt) {
        return jwt.getClaimAsString(CLAIM_API_CLIENT) != null;
    }

    public static List<String> scopes(org.springframework.security.oauth2.jwt.Jwt jwt) {
        String scope = jwt.getClaimAsString(CLAIM_SCOPE);
        return scope == null || scope.isBlank() ? List.of() : List.of(scope.split(" "));
    }

    public static boolean isSupport(org.springframework.security.oauth2.jwt.Jwt jwt) {
        return jwt.getClaimAsString(CLAIM_SUPPORT_GRANT) != null;
    }

    public static boolean isPlatform(org.springframework.security.oauth2.jwt.Jwt jwt) {
        return REALM_PLATFORM.equals(jwt.getClaimAsString(CLAIM_REALM));
    }

    public record AccessToken(String value, Instant expiresAt, long expiresInSeconds) {
    }
}

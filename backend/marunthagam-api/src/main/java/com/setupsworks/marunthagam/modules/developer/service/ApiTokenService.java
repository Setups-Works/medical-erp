package com.setupsworks.marunthagam.modules.developer.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.setupsworks.marunthagam.common.crypto.OneTimeTokens;
import com.setupsworks.marunthagam.modules.developer.repository.ApiClientStore;
import com.setupsworks.marunthagam.modules.developer.repository.ApiClientStore.Secret;
import com.setupsworks.marunthagam.security.ApiClientGate;
import com.setupsworks.marunthagam.security.JwtTokenService;
import com.setupsworks.marunthagam.security.TenantStatusGate;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.stereotype.Service;

/** OAuth 2.0 client credentials (RFC 6749 §4.4): a key id and secret for a short-lived token. */
@Service
public class ApiTokenService {

    private final ApiClientStore store;
    private final ApiClientGate gate;
    private final TenantStatusGate tenants;
    private final JwtTokenService tokens;
    private final DeveloperProperties properties;
    private final Clock clock;

    ApiTokenService(ApiClientStore store, ApiClientGate gate, TenantStatusGate tenants, JwtTokenService tokens,
            DeveloperProperties properties, Clock clock) {
        this.store = store;
        this.gate = gate;
        this.tenants = tenants;
        this.tokens = tokens;
        this.properties = properties;
        this.clock = clock;
    }

    @Schema(name = "ApiToken")
    public record Token(@JsonProperty("access_token") String accessToken, @JsonProperty("token_type") String tokenType,
            @JsonProperty("expires_in") long expiresIn, String scope) {
    }

    /** {@code error} is one of the words of RFC 6749 §5.2. */
    public static class TokenRefused extends RuntimeException {

        private final String error;

        TokenRefused(String error, String description) {
            super(description);
            this.error = error;
        }

        public String error() {
            return error;
        }
    }

    /** {@code scope}: fewer scopes than the key has, or blank for all of them. */
    public Token issue(String grantType, String clientId, String secret, String scope, String ip) {
        if (!"client_credentials".equals(grantType)) {
            throw new TokenRefused("unsupported_grant_type", "Send grant_type=client_credentials.");
        }
        if (clientId == null || secret == null) {
            throw invalid();
        }
        String hash = OneTimeTokens.sha256Hex(secret);
        Secret stored = store.secret(clientId).filter(s -> same(hash, s.hash()) || (s.previousHash() != null
                && s.previousValidUntil().isAfter(clock.instant()) && same(hash, s.previousHash())))
                .orElseThrow(ApiTokenService::invalid);
        ApiClientGate.Active key = gate.active(stored.tenantId(), stored.id()).orElseThrow(ApiTokenService::invalid);
        if (tenants.isSuspended(key.tenantId()) || !ApiClientGate.ipAllowed(key.allowedIps(), ip)) {
            throw new TokenRefused("unauthorized_client", "This API key can't be used right now or from this address.");
        }
        List<String> asked = scope == null || scope.isBlank() ? key.scopes() : Arrays.asList(scope.trim().split("\\s+"));
        if (!key.scopes().containsAll(asked)) {
            throw new TokenRefused("invalid_scope", "The key doesn't have every scope you asked for.");
        }
        var token = tokens.issueApiClient(key.ownerId(), key.tenantId(), key.id(), key.name(), asked, properties.tokenTtl());
        return new Token(token.value(), "Bearer", token.expiresInSeconds(), String.join(" ", asked));
    }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
    }

    private static TokenRefused invalid() {
        return new TokenRefused("invalid_client", "Unknown key, wrong secret, or the key no longer works.");
    }
}

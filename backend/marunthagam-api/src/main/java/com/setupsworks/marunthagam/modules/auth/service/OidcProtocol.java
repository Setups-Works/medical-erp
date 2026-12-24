package com.setupsworks.marunthagam.modules.auth.service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.Set;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.BadJOSEException;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** OpenID Connect authorization code with PKCE. The ID token is checked for signature, issuer, audience, expiry and nonce. */
@Component
class OidcProtocol {

    record Provider(String authorization, URI token, URI keys) {
    }

    private final JsonMapper json;
    private final SsoStore store;
    private final Clock clock;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    OidcProtocol(JsonMapper json, SsoStore store, Clock clock) {
        this.json = json;
        this.store = store;
        this.clock = clock;
    }

    Provider discover(String issuer) {
        String base = issuer.endsWith("/") ? issuer.substring(0, issuer.length() - 1) : issuer;
        JsonNode doc = call(HttpRequest.newBuilder(store.providerUrl(base + "/.well-known/openid-configuration")).GET());
        if (!issuer.equals(doc.path("issuer").asString(""))) {
            throw new SsoRejected("SSO_PROVIDER_ERROR", "the provider names a different issuer");
        }
        String authorization = doc.path("authorization_endpoint").asString("");
        store.providerUrl(authorization);
        return new Provider(authorization, store.providerUrl(doc.path("token_endpoint").asString("")), store.providerUrl(doc.path("jwks_uri").asString("")));
    }

    static String authorizationUrl(Provider provider, String clientId, String redirect, String state, String nonce, String verifier) {
        return provider.authorization() + (provider.authorization().contains("?") ? "&" : "?") + "response_type=code&scope=" + enc("openid email profile") + "&client_id=" + enc(clientId)
                + "&redirect_uri=" + enc(redirect) + "&state=" + enc(state) + "&nonce=" + enc(nonce) + "&code_challenge_method=S256&code_challenge=" + challenge(verifier);
    }

    /** Swaps the code for an ID token and returns its checked claims. */
    JWTClaimsSet exchange(String issuer, String clientId, String clientSecret, String redirect, String code, String verifier, String nonce) {
        Provider provider = discover(issuer);
        StringBuilder form = new StringBuilder("grant_type=authorization_code&code=").append(enc(code)).append("&redirect_uri=").append(enc(redirect))
                .append("&client_id=").append(enc(clientId)).append("&code_verifier=").append(enc(verifier));
        if (clientSecret != null) {
            form.append("&client_secret=").append(enc(clientSecret));
        }
        JsonNode tokens = call(HttpRequest.newBuilder(provider.token()).header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form.toString())));
        try {
            JWKSet keys = JWKSet.parse(json.writeValueAsString(call(HttpRequest.newBuilder(provider.keys()).GET())));
            var processor = new DefaultJWTProcessor<SecurityContext>();
            processor.setJWSKeySelector(new JWSVerificationKeySelector<>(Set.of(JWSAlgorithm.RS256, JWSAlgorithm.RS384, JWSAlgorithm.RS512, JWSAlgorithm.PS256, JWSAlgorithm.ES256, JWSAlgorithm.ES384),
                    new ImmutableJWKSet<>(keys)));
            // Claims are checked below, against this business's own settings and the server clock.
            processor.setJWTClaimsSetVerifier((claims, context) -> {
            });
            JWTClaimsSet claims = processor.process(tokens.path("id_token").asString(""), null);
            Date expires = claims.getExpirationTime();
            if (!issuer.equals(claims.getIssuer()) || !claims.getAudience().contains(clientId) || expires == null || expires.toInstant().isBefore(clock.instant())
                    || !nonce.equals(claims.getStringClaim("nonce"))) {
                throw new SsoRejected("SSO_RESPONSE_INVALID", "the ID token's claims don't match");
            }
            return claims;
        } catch (ParseException | BadJOSEException | JOSEException e) {
            throw new SsoRejected("SSO_RESPONSE_INVALID", "the ID token failed its check: " + e.getClass().getSimpleName());
        }
    }

    private JsonNode call(HttpRequest.Builder request) {
        try {
            HttpResponse<String> response = http.send(request.timeout(Duration.ofSeconds(15)).header("Accept", "application/json").build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new SsoRejected("SSO_PROVIDER_ERROR", "the provider answered " + response.statusCode());
            }
            return json.readTree(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SsoRejected("SSO_PROVIDER_ERROR", "interrupted");
        } catch (IOException | tools.jackson.core.JacksonException e) {
            throw new SsoRejected("SSO_PROVIDER_ERROR", "the provider couldn't be read: " + e.getClass().getSimpleName());
        }
    }

    private static String challenge(String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

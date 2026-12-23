package com.setupsworks.meno.modules.subscription.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** LIC-04: the plan as a signed statement (EdDSA JWS), good for seven days. The private key is a deployment secret. */
@Service
public class LicenseCertificateService {

    private static final Duration LIFETIME = Duration.ofDays(7);
    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();

    @Schema(name = "LicenseCertificate")
    public record Certificate(String certificate, Instant expiresAt) {
    }

    private final LicenseActivationService licenses;
    private final String signingKey;
    private final String kid;
    private final Clock clock;

    LicenseCertificateService(LicenseActivationService licenses,
            @Value("${meno.subscription.license.signing-key:}") String signingKey,
            @Value("${meno.subscription.license.signing-kid:}") String kid, Clock clock) {
        this.licenses = licenses;
        this.signingKey = signingKey.trim();
        this.kid = kid.trim();
        this.clock = clock;
    }

    /** Needs subscription.license.view (checked by the state read). */
    public Certificate issue() {
        var state = licenses.current();
        if (signingKey.isEmpty() || kid.isEmpty()) {
            throw new MenoException(HttpStatus.SERVICE_UNAVAILABLE, "SUBSCRIPTION_CERTIFICATE_NOT_CONFIGURED",
                    "License certificates are not set up on this server.");
        }
        if (state.plan() == null) {
            throw new MenoException(HttpStatus.CONFLICT, "SUBSCRIPTION_NO_PLAN", "This business has no plan yet.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        Instant now = clock.instant();
        Instant expires = now.plus(LIFETIME);
        var limits = state.limits();
        String payload = "{\"sub\":" + text(tenantId.toString()) + ",\"plan\":" + text(state.plan().code())
                + ",\"edition\":" + text(state.plan().edition()) + ",\"maxUsers\":" + limits.maxUsers()
                + ",\"maxBranches\":" + limits.maxBranches() + ",\"maxDevices\":" + limits.maxDevices()
                + ",\"maxInvoicesPerMonth\":" + limits.maxInvoicesPerMonth() + ",\"features\":["
                + state.features().stream().map(LicenseCertificateService::text).collect(Collectors.joining(","))
                + "],\"validFrom\":" + date(state.validFrom()) + ",\"validUntil\":" + date(state.validUntil())
                + ",\"graceDays\":" + state.graceDays() + ",\"iat\":" + now.getEpochSecond() + ",\"exp\":"
                + expires.getEpochSecond() + "}";
        return new Certificate(sign(payload, kid, privateKey()), expires);
    }

    private PrivateKey privateKey() {
        try {
            return KeyFactory.getInstance("Ed25519")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(signingKey)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("meno.subscription.license.signing-key is not an Ed25519 PKCS8 key", e);
        }
    }

    static String sign(String payload, String kid, PrivateKey key) {
        String head = "{\"alg\":\"EdDSA\",\"typ\":\"JWT\",\"kid\":" + text(kid) + "}";
        String input = URL.encodeToString(head.getBytes(StandardCharsets.UTF_8)) + "."
                + URL.encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initSign(key);
            signature.update(input.getBytes(StandardCharsets.US_ASCII));
            return input + "." + URL.encodeToString(signature.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Signing the license certificate failed", e);
        }
    }

    private static String date(LocalDate d) {
        return d == null ? "null" : text(d.toString());
    }

    private static String text(String v) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : v.toCharArray()) {
            if (c == '"' || c == '\\') {
                b.append('\\').append(c);
            } else if (c < 0x20) {
                b.append(String.format("\\u%04x", (int) c));
            } else {
                b.append(c);
            }
        }
        return b.append('"').toString();
    }
}

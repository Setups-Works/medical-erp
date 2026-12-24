package com.setupsworks.marunthagam.modules.subscription.service;

import java.util.Optional;

import com.setupsworks.marunthagam.modules.subscription.api.LicenseCertificates;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseStore;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** LIC-04: the plan as a signed statement (EdDSA JWS), good for seven days. The private key is a deployment secret. */
@Service
public class LicenseCertificateService implements LicenseCertificates {

    private static final Logger log = LoggerFactory.getLogger(LicenseCertificateService.class);

    private static final Duration LIFETIME = Duration.ofDays(7);
    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();

    @Schema(name = "LicenseCertificate")
    public record Certificate(String certificate, Instant expiresAt) {
    }

    private final SubscriptionStore subscriptions;
    private final LicenseStore licenses;
    private final TransactionTemplate tx;
    private final String signingKey;
    private final String kid;
    private final Clock clock;

    LicenseCertificateService(SubscriptionStore subscriptions, LicenseStore licenses,
            PlatformTransactionManager transactions,
            @Value("${meno.subscription.license.signing-key:}") String signingKey,
            @Value("${meno.subscription.license.signing-kid:}") String kid, Clock clock) {
        this.subscriptions = subscriptions;
        this.licenses = licenses;
        this.tx = new TransactionTemplate(transactions);
        this.signingKey = signingKey.trim();
        this.kid = kid.trim();
        this.clock = clock;
    }

    /** For any signed-in person: counter staff need it too, to show the plan while offline. */
    public Certificate issue() {
        if (signingKey.isEmpty() || kid.isEmpty()) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "SUBSCRIPTION_CERTIFICATE_NOT_CONFIGURED",
                    "License certificates are not set up on this server.");
        }
        return build(TenantContext.requireTenantId()).orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT,
                "SUBSCRIPTION_NO_PLAN", "This business has no plan yet."));
    }

    @Override
    public Optional<String> forTenant(UUID tenantId) {
        if (signingKey.isEmpty() || kid.isEmpty()) {
            return Optional.empty();
        }
        try {
            return build(tenantId).map(Certificate::certificate);
        } catch (RuntimeException e) {
            log.warn("Couldn't sign a license certificate", e);
            return Optional.empty();
        }
    }

    private Optional<Certificate> build(UUID tenantId) {
        return TenantContext.callAsSystem(() -> tx.execute(s -> subscriptions.find(tenantId).map(sub -> {
            Instant now = clock.instant();
            Instant expires = now.plus(LIFETIME);
            String licenseId = licenses.findLive(tenantId).map(l -> l.id().toString()).orElse(null);
            String payload = "{\"sub\":" + text(tenantId.toString()) + ",\"tid\":" + text(tenantId.toString())
                    + ",\"lic\":" + (licenseId == null ? "null" : text(licenseId))
                    + ",\"plan\":" + text(sub.planCode()) + ",\"edition\":" + text(sub.edition())
                    + ",\"maxUsers\":" + sub.maxUsers() + ",\"maxBranches\":" + sub.maxBranches()
                    + ",\"maxDevices\":" + sub.maxDevices() + ",\"maxInvoicesPerMonth\":" + sub.maxInvoicesPerMonth()
                    + ",\"features\":[" + sub.features().stream().map(LicenseCertificateService::text)
                            .collect(Collectors.joining(","))
                    + "],\"validFrom\":" + date(sub.startsOn()) + ",\"validUntil\":" + date(sub.endsOn())
                    + ",\"graceUntil\":" + date(sub.endsOn().plusDays(sub.graceDays()))
                    + ",\"graceDays\":" + sub.graceDays() + ",\"iat\":" + now.getEpochSecond() + ",\"exp\":"
                    + expires.getEpochSecond() + "}";
            return new Certificate(sign(payload, kid, privateKey()), expires);
        })));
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

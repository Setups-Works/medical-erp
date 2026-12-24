package com.setupsworks.marunthagam.modules.identity.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Passkeys for the business's people (SEC-13): the relying party id (the site's domain) and the origins the browser may use. Without them passkeys are off and the page says so. Challenges live
 * {@code challengeSeconds}; a person may hold at most {@code maxPasskeys}.
 */
@ConfigurationProperties("meno.identity.webauthn")
public record IdentityWebAuthnProperties(String rpId, @DefaultValue("Marunthagam") String rpName, List<String> origins, @DefaultValue("300") int challengeSeconds, @DefaultValue("5") int maxPasskeys) {

    public IdentityWebAuthnProperties {
        origins = origins == null ? List.of() : List.copyOf(origins);
        if (challengeSeconds < 30 || maxPasskeys < 1) {
            throw new IllegalArgumentException("meno.identity.webauthn: challengeSeconds at least 30, maxPasskeys at least 1");
        }
    }

    public boolean configured() {
        return rpId != null && !rpId.isBlank() && !origins.isEmpty();
    }
}

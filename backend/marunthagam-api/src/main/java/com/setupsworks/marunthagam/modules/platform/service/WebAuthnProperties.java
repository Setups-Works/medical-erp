package com.setupsworks.marunthagam.modules.platform.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where the hardware-key ceremony happens (SEC-06). The relying-party id is the web site's host name and each origin is
 * a full address the staff console is served from. Empty means hardware keys are not set up yet: keys can't be added
 * and the "keys required" switch can't be turned on.
 */
@ConfigurationProperties("meno.platform.webauthn")
public record WebAuthnProperties(String rpId, String rpName, List<String> origins) {

    public WebAuthnProperties {
        origins = origins == null ? List.of() : List.copyOf(origins);
        rpName = rpName == null || rpName.isBlank() ? "Marunthagam staff" : rpName;
    }

    public boolean configured() {
        return rpId != null && !rpId.isBlank() && !origins.isEmpty();
    }
}

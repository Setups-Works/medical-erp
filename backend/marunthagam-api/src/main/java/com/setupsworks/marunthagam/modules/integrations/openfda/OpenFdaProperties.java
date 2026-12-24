package com.setupsworks.marunthagam.modules.integrations.openfda;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * openFDA drug label reference (INT-10). Default "none": every lookup answers "unavailable". "openfda" enables the
 * adapter. The key is optional (it only raises the rate limit) and comes from Key Vault / app settings, never git.
 * Labels are updated weekly by the provider, so a copy is kept for a week by default.
 */
@ConfigurationProperties("meno.integrations.openfda")
public record OpenFdaProperties(
        @DefaultValue("none") String provider,
        @DefaultValue("https://api.fda.gov") String baseUrl,
        String apiKey,
        @DefaultValue("5s") Duration timeout,
        @DefaultValue("168h") Duration labelCacheTtl,
        @DefaultValue("500") int labelCacheMax,
        @DefaultValue("10") int maxResults) {
}

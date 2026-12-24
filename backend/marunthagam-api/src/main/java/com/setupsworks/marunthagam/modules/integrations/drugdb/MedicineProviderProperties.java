package com.setupsworks.marunthagam.modules.integrations.drugdb;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Indian medicine data provider (FEATURES.md 22.6). Default "none": every lookup answers "unavailable" and the form
 * is filled by hand. "drugdb" enables the DrugDB adapter. The key is from Key Vault / app settings, never git; keyless
 * access is for evaluation only (a paid plan is needed for production, R-46).
 */
@ConfigurationProperties("meno.integrations.medicine")
public record MedicineProviderProperties(
        @DefaultValue("none") String provider,
        @DefaultValue("https://drugdb.in") String baseUrl,
        String apiKey,
        @DefaultValue("5s") Duration timeout,
        @DefaultValue("1h") Duration productCacheTtl,
        @DefaultValue("500") int productCacheMax) {
}

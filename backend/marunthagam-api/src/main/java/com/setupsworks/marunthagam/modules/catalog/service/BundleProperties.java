package com.setupsworks.marunthagam.modules.catalog.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of bundles / kits (rule 13: configuration, not code). Builder's choices, Prakalya to confirm: a bundle is made
 * of at least 2 and at most 20 different medicines.
 */
@ConfigurationProperties("meno.catalog.bundle")
public record BundleProperties(@DefaultValue("2") int minComponents, @DefaultValue("20") int maxComponents) {

    public BundleProperties {
        if (minComponents < 1 || maxComponents < minComponents) {
            throw new IllegalArgumentException(
                    "meno.catalog.bundle: min-components must be at least 1 and not above max-components");
        }
    }
}

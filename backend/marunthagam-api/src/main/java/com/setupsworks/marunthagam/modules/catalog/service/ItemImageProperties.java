package com.setupsworks.marunthagam.modules.catalog.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of medicine photos (CAT-13; rule 13: configuration, not code). Builder's choice, Prakalya to confirm: up to 5
 * photos of at most 1 MB each (MASTER_FIELDS.md: "jpg/png ≤ 1 MB"). The database holds hard ceilings of 5 MB.
 */
@ConfigurationProperties("meno.catalog.images")
public record ItemImageProperties(@DefaultValue("5") int maxPerItem, @DefaultValue("1048576") long maxBytes) {

    public ItemImageProperties {
        if (maxPerItem < 1 || maxPerItem > 20) {
            throw new IllegalArgumentException("meno.catalog.images: max-per-item must be 1 to 20");
        }
        if (maxBytes < 1 || maxBytes > 5_242_880L) {
            throw new IllegalArgumentException("meno.catalog.images: max-bytes must be 1 to 5242880");
        }
    }
}

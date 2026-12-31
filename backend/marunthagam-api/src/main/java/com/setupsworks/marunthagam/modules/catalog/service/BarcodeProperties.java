package com.setupsworks.marunthagam.modules.catalog.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the barcode master (rule 13: configuration, not code). Builder's choice, Prakalya to confirm: a medicine
 * may carry up to 20 barcodes (strip, carton, outer, each supplier's own); more is refused with 422
 * CATALOG_BARCODE_LIMIT.
 */
@ConfigurationProperties("meno.catalog.barcode")
public record BarcodeProperties(@DefaultValue("20") int maxPerItem) {

    public BarcodeProperties {
        if (maxPerItem < 1) {
            throw new IllegalArgumentException("meno.catalog.barcode: max-per-item must be positive");
        }
    }
}

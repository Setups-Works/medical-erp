package com.setupsworks.marunthagam.modules.platform.service;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the scheduled refresh reads each list from, by dataset code ({@code PINCODE}, {@code IFSC}). Nothing is set by
 * default: whoever deploys confirms the source's licence before adding its address.
 */
@ConfigurationProperties("meno.platform.reference-refresh")
public record ReferenceRefreshProperties(Map<String, String> urls, @DefaultValue("104857600") long maxBytes) {

    public ReferenceRefreshProperties {
        urls = urls == null ? Map.of() : urls;
    }
}

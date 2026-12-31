package com.setupsworks.marunthagam.modules.tenancy.service;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How a computer's own series starts out (POS-15): the letters before its counter per document type, and the digits. With 5
 * digits the longest prefix is 4 characters (GST Rule 46: 16 in all). The owner can change a series until its first number.
 */
@ConfigurationProperties("meno.numbering.device")
record DeviceSeriesProperties(Map<String, String> prefixes, @DefaultValue("5") int padding) {

    DeviceSeriesProperties {
        prefixes = prefixes == null || prefixes.isEmpty() ? Map.of("INV", "D", "CN", "R") : Map.copyOf(prefixes);
    }
}

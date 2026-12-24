package com.setupsworks.marunthagam.modules.files.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the file store. {@code maxInlineBytes} is the ceiling for a file kept in the database (builder's choice,
 * Nitheesh to confirm: 5 MB; larger files wait for object storage). {@code maxInflatedBytes} caps what an xlsx may
 * expand to when it is checked.
 */
@ConfigurationProperties("meno.files")
public record FileProperties(
        @DefaultValue("5242880") long maxInlineBytes,
        @DefaultValue("52428800") long maxInflatedBytes) {

    public FileProperties {
        if (maxInlineBytes < 1 || maxInflatedBytes < maxInlineBytes) {
            throw new IllegalArgumentException("meno.files: max-inline-bytes must be positive and max-inflated-bytes "
                    + "at least as large");
        }
    }
}

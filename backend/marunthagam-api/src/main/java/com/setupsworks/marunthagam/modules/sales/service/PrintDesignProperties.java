package com.setupsworks.marunthagam.modules.sales.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Limits of the print designer (DOC-05; rule 13: configuration). Builder's choice, confidence C: at most 5 copies (the database allows the same), labels of 40 characters, a logo of 512 KB. */
@ConfigurationProperties("meno.sales.print-design")
public record PrintDesignProperties(@DefaultValue("5") int maxCopies, @DefaultValue("40") int maxLabel, @DefaultValue("1000") int maxTerms, @DefaultValue("524288") long maxLogoBytes, @DefaultValue("Original") String defaultLabel) {

    public PrintDesignProperties {
        if (maxCopies < 1 || maxCopies > 5 || maxLabel < 1 || maxTerms < 1 || maxTerms > 1000 || maxLogoBytes < 1 || defaultLabel.isBlank()) {
            throw new IllegalArgumentException("meno.sales.print-design: maxCopies 1 to 5, maxTerms 1 to 1000, other limits positive");
        }
    }
}

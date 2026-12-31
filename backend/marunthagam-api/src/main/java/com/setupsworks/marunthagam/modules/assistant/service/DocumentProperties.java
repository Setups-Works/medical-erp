package com.setupsworks.marunthagam.modules.assistant.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** AIA-12 limits ({@code meno.assistant.documents.*}); builder's starting values, all configurable. */
@ConfigurationProperties("meno.assistant.documents")
public record DocumentProperties(@DefaultValue("5242880") long maxBytes, @DefaultValue("50") int maxDocuments, @DefaultValue("200") int maxPages,
        @DefaultValue("1200") int chunkChars, @DefaultValue("150") int chunkOverlap, @DefaultValue("5") int results, @DefaultValue("0.2") double minSimilarity,
        @DefaultValue("600") int snippetChars) {
}

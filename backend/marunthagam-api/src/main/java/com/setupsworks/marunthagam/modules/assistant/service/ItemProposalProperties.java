package com.setupsworks.marunthagam.modules.assistant.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** MKT-09 limits: how much of a bill goes to the model in one question. Its answer is short ({@code meno.ai.max-tokens}), so few lines at a time. */
@ConfigurationProperties("meno.assistant.items")
public record ItemProposalProperties(@DefaultValue("8") int linesPerQuestion, @DefaultValue("30") int maxCells, @DefaultValue("200") int maxCellChars) {
}

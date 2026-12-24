package com.setupsworks.marunthagam.modules.purchase.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Chain indents (PUR-20). Builder's choices, confidence C (RESEARCHED_ANSWERS.md): configuration, not code. */
@ConfigurationProperties("meno.purchase.indent")
public record IndentProperties(@DefaultValue("200") int maxLines, @DefaultValue("200") int suggestionLimit,
        @DefaultValue("60") int maxNeededByDays) {
}

package com.setupsworks.marunthagam.modules.inventory.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Stock count limits (INV-09), configuration not code; builder's choices (RESEARCHED_ANSWERS.md). {@code maxLines}: most batches one count may hold; {@code maxItems}: most medicines a cycle count may name. */
@Validated
@ConfigurationProperties("meno.inventory.count")
public record StockCountProperties(@DefaultValue("5000") @Min(1) @Max(20000) int maxLines, @DefaultValue("200") @Min(1) @Max(2000) int maxItems) {
}

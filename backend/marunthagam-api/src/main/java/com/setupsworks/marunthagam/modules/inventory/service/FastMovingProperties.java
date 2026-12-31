package com.setupsworks.marunthagam.modules.inventory.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * ABC ranking (ANX-02). Builder's choices, confidence C (RESEARCHED_ANSWERS.md): configuration, not code.
 *
 * @param aPercent items that make up the first this-many percent of the measure are class A
 * @param bPercent items up to this cumulative percent (after A) are class B, the rest C
 * @param windowDays default length of the period, ending today
 * @param maxDays the longest period a request may ask for
 */
@Validated
@ConfigurationProperties("meno.inventory.abc")
public record FastMovingProperties(@DefaultValue("80") @Min(1) @Max(99) int aPercent, @DefaultValue("95") @Min(2) @Max(100) int bPercent,
        @DefaultValue("90") @Min(1) @Max(366) int windowDays, @DefaultValue("366") @Min(1) @Max(1096) int maxDays) {
}

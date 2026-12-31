package com.setupsworks.marunthagam.modules.sales.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Quotations (POS-19). Builder's choices, confidence C: how long an offer stands by default and at most, and how many lines it may carry. */
@Validated
@ConfigurationProperties("meno.sales.quotation")
public record QuotationProperties(@DefaultValue("7") @Min(1) @Max(90) int defaultValidityDays, @DefaultValue("90") @Min(1) @Max(365) int maxValidityDays, @DefaultValue("100") @Min(1) @Max(500) int maxLines) {
}

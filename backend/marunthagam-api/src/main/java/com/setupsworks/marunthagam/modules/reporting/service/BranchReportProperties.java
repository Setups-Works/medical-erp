package com.setupsworks.marunthagam.modules.reporting.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** {@code meno.reporting.branches.*}: the longest period the branch comparison reads in one go, in days. */
@Validated
@ConfigurationProperties(prefix = "meno.reporting.branches")
public record BranchReportProperties(@DefaultValue("366") @Min(1) @Max(3660) int maxRangeDays) {
}

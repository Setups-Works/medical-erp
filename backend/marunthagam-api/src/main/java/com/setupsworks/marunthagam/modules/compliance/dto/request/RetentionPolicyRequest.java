package com.setupsworks.marunthagam.modules.compliance.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@Schema(name = "RetentionPolicyRequest")
public record RetentionPolicyRequest(@Min(1) @Max(30) int keepYears, boolean legalHold) {
}

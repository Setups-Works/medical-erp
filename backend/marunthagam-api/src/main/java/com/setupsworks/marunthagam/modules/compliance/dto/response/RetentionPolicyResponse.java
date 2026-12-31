package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RetentionPolicy")
public record RetentionPolicyResponse(String code, String label, String legalBasis, String sourceUrl, int minimumYears, int keepYears,
        boolean legalHold) {
}

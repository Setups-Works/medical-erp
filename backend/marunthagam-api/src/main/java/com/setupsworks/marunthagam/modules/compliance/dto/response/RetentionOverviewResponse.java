package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RetentionOverview")
public record RetentionOverviewResponse(List<RetentionPolicyResponse> policies, List<DeletionRequestResponse> requests) {
}

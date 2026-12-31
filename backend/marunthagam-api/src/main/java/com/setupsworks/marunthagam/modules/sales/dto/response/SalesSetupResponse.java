package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** What is set, and what can be picked (inactive routes and salesmen only when already set). */
@Schema(name = "SalesSetup")
public record SalesSetupResponse(String rateLevel, UUID routeId, UUID salesmanId, Long version,
        List<RateLevelResponse> rateLevels, List<SalesChoiceResponse> routes,
        List<SalesChoiceResponse> salesmen, UUID agentId, String salesmanCommissionPercent,
        String agentCommissionPercent, List<SalesChoiceResponse> agents) {
}

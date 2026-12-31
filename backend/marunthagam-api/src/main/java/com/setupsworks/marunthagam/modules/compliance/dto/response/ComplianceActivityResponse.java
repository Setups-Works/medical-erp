package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ComplianceActivity")
public record ComplianceActivityResponse(Instant at, String user, String action, String record, String summary) {
}

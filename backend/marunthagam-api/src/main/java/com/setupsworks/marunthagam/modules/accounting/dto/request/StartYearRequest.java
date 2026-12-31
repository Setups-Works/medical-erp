package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "YearStartRequest")
public record StartYearRequest(UUID companyId) {
}

package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "LedgerList")
public record LedgerListResponse(LocalDate asOn, List<String> kinds, List<LedgerResponse> items) {
}

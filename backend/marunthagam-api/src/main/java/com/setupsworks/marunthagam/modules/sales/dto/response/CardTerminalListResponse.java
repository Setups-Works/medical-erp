package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code branches}: where this person may add a machine. */
@Schema(name = "CardTerminalList")
public record CardTerminalListResponse(List<CardTerminalResponse> items, List<CardTerminalBranchResponse> branches) {
}

package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RcmBranch")
public record RcmBranchResponse(UUID id, String name) {
}

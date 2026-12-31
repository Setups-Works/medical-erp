package com.setupsworks.marunthagam.modules.compliance.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(name = "DeletionDecisionRequest")
public record DeletionDecisionRequest(boolean done, @Size(max = 500) String note) {
}

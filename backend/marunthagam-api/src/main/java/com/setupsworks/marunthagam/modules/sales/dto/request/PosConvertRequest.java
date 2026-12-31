package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

@Schema(name = "PosConvertRequest")
public record PosConvertRequest(UUID branchId, @NotEmpty @Size(max = 100) List<@Valid PosConvertLineRequest> lines) {
}

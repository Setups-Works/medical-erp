package com.setupsworks.marunthagam.modules.taxation.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "Gstr2bImportRequest")
public record Gstr2bImportRequest(@NotNull @Size(min = 1, max = 5000) List<@Valid Gstr2bLineRequest> lines) {
}

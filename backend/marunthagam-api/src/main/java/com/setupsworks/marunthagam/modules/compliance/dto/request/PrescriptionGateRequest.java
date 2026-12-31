package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code invoiceId} is the sale being linked (null for a bill not yet posted). */
@Schema(name = "GateRequest")
public record PrescriptionGateRequest(@NotNull UUID branchId, @NotEmpty @Size(max = 200) List<@NotNull UUID> itemIds, UUID prescriptionId,
        UUID invoiceId) {
}

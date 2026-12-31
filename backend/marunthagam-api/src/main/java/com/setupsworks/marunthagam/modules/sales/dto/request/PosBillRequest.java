package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "PosBillRequest")
public record PosBillRequest(UUID branchId, UUID partyId, @Size(max = 200) String customerName, UUID prescriptionId,
        @Size(max = 6) String billDiscountPct, @NotNull @Size(max = 100) List<@Valid PosLineRequest> lines,
        @Size(max = 10) List<@Valid PosPaymentRequest> payments, @Valid PosWalkInRequest walkIn, UUID doctorId,
        @Size(max = 100) List<@Valid PosServiceRequest> services, @Size(max = 200) List<@Size(max = 200) String> safetyConfirmed,
        @Pattern(regexp = "^$|^[A-Za-z0-9-]{3,20}$", message = "Use 3 to 20 letters, digits or hyphens.") String couponCode, UUID pharmacistId) {
}

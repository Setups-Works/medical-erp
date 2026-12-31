package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CommissionVouchers")
public record CommissionListResponse(List<CommissionVoucherResponse> items, List<Payee> payees) {

    /** {@code percent} is the master's; null when only some of their customers have one. */
    @Schema(name = "CommissionPayee")
    public record Payee(UUID id, String name, String percent, String payeeType) {
    }
}

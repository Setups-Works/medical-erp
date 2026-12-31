package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code chequeModesConfigured} false = the master marks no cheque mode, so cheque details are optional for every mode. */
@Schema(name = "CustomerReceiptOptions")
public record CustomerReceiptOptionsResponse(List<Mode> modes, boolean chequeModesConfigured, List<Branch> branches,
        Limits limits, LocalDate today, boolean countPdcBeforeClearance, String businessName) {

    @Schema(name = "CustomerReceiptMode")
    public record Mode(String code, String name, boolean cheque) {
    }

    @Schema(name = "CustomerReceiptBranch")
    public record Branch(UUID id, String name, boolean headOffice) {
    }

    @Schema(name = "CustomerReceiptLimits")
    public record Limits(int maxFutureDays, int maxPdcDays, int maxAllocations, int referenceMax, int chequeNoMax,
            int chequeBankMax, int reasonMax) {
    }
}

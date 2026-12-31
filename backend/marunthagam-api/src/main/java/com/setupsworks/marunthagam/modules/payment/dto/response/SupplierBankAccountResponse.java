package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SupplierBankAccount")
public record SupplierBankAccountResponse(UUID id, String holderName, String ifsc, String bankName, String branchName,
        String accountLast4, String upiId, boolean primary, Instant updatedAt, long version) {
}

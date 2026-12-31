package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BankAccount")
public record BankAccountResponse(UUID id, String holderName, String ifsc, String bankName, String branchName,
        String accountLast4, boolean active, Instant updatedAt, long version) {
}

package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A change waiting for a second person. {@code mine}: the signed-in person asked for it (so can withdraw, not approve it). */
@Schema(name = "PendingBankChange")
public record SupplierBankChangeResponse(UUID id, String holderName, String ifsc, String bankName, String branchName,
        String accountLast4, String upiId, String kind, Instant requestedAt, boolean mine) {
}

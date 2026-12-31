package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BounceView")
public record ChequeBounceResponse(UUID id, UUID receiptId, String receiptDocNo, UUID customerId, String customerName,
        String chequeNo, String chequeBank, LocalDate chequeDate, String amount, LocalDate bouncedOn,
        String reasonCode, String reasonLabel, String note, String charge, boolean chargeBilled, Instant createdAt) {
}

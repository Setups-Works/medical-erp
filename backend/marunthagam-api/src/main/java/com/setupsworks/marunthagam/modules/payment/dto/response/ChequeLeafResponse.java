package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeLeaf")
public record ChequeLeafResponse(UUID id, UUID bookId, String number, String status, String payee, String amount,
        LocalDate chequeDate, UUID supplierPaymentId, String memo, String reason, Instant issuedAt,
        Instant clearedAt, String bankName, String accountLast4, long version) {
}

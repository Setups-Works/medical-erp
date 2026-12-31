package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeBook")
public record ChequeBookResponse(UUID id, UUID bankAccountId, String bankName, String accountLast4, UUID formatId,
        String formatName, String fromNo, String toNo, int leaves, long unused, long issued, long cleared,
        long cancelled, long voided, String nextLeaf, String status, long version) {
}

package com.setupsworks.marunthagam.modules.payment.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeBookRequest")
public record ChequeBookRequest(UUID bankAccountId, UUID formatId, Integer fromNo, Integer toNo) {
}

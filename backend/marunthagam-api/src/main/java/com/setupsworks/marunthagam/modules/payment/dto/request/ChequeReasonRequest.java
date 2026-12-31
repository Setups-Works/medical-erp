package com.setupsworks.marunthagam.modules.payment.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeReasonRequest")
public record ChequeReasonRequest(String reason) {
}

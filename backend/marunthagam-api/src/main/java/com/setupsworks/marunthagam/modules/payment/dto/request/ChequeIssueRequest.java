package com.setupsworks.marunthagam.modules.payment.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeIssueRequest")
public record ChequeIssueRequest(Integer leafNo, String payee, String amount, LocalDate chequeDate,
        UUID supplierPaymentId, String memo) {
}

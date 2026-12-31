package com.setupsworks.marunthagam.modules.payment.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Size;

@Schema(name = "BankChangeDecision")
public record SupplierBankChangeRejectRequest(@Size(max = 200) String note) {
}

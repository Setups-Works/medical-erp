package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code account} is null while the supplier has none; {@code pending} is null when no change is waiting. */
@Schema(name = "SupplierBank")
public record SupplierBankResponse(SupplierBankAccountResponse account, List<SupplierBankAccountResponse> others,
        SupplierBankChangeResponse pending, boolean approvalRequired, int maxAccounts) {
}

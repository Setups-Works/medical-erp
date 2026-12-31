package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GiftVoucher", description = "state ACTIVE, USED, EXPIRED, CANCELLED (refunded) or CLOSED (expired balance moved to income). code only for sales.voucher.manage on the single voucher.")
public record GiftVoucherResponse(UUID id, String last4, String code, UUID branchId, String branchName, String value, String balance, LocalDate soldOn, LocalDate expiresOn, UUID partyId, String partyName,
        String recipient, String state, long version, boolean fromReturn, List<GiftVoucherEntryResponse> entries) {
}

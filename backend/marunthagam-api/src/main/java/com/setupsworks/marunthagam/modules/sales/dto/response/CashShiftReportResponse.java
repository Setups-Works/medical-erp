package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CashShiftReport")
public record CashShiftReportResponse(UUID id, UUID branchId, String branchName, String status, Instant openedAt, UUID openedBy, Instant closedAt, UUID closedBy, String openingFloat, int bills, String salesTotal,
        List<CashShiftTenderResponse> tenders, String cashSales, String expectedCash, String countedCash, String variance, String closeNote, List<CashShiftCountResponse> counts, boolean live, long version, String cashRefunds, String voucherCash,
        List<CashShiftCardMachineResponse> cardMachines) {
}

package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ScheduleXRecords")
public record ScheduleXRecordsResponse(long missing, List<ScheduleXCopyResponse> copies, List<ScheduleXReceiptResponse> receipts) {
}

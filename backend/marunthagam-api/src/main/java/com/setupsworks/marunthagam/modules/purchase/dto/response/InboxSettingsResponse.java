package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code address} is null until the address is set up; {@code available} false until the server takes mail. */
@Schema(name = "InboxSettings")
public record InboxSettingsResponse(boolean available, String address, UUID branchId, List<InboxBranchResponse> branches,
        long maxFileBytes) {
}

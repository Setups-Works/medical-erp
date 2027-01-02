package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentSendResult")
public record IndentSendResponse(UUID stockTransferId, String stockTransferNo, int lines) {
}

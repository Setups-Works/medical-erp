package com.setupsworks.marunthagam.modules.purchase.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "InboxReceived")
public record InboxReceivedResponse(int bills) {
}

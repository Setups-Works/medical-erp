package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderEmail")
public record OrderEmailResponse(String sentTo, String status, Instant sentAt, String sentByName) {
}

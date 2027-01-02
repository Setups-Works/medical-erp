package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentDocRef")
public record IndentDocRefResponse(UUID id, String docNo, String status) {
}

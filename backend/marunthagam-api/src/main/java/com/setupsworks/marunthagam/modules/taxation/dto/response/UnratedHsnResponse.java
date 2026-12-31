package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UnratedHsn")
public record UnratedHsnResponse(String hsn, long itemCount) {
}

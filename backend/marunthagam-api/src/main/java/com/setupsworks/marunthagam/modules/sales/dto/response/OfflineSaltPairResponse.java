package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OfflineSaltPair")
public record OfflineSaltPairResponse(String salt, String otherSalt) {
}

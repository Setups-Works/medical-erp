package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GiftVoucherOptions")
public record GiftVoucherOptionsResponse(List<GiftVoucherChoiceResponse> branches, List<GiftVoucherChoiceResponse> tenders, String maxValue, LocalDate expiresOn) {
}

package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChequeOptions")
public record ChequeOptionsResponse(int maxLeaves, int maxPostDatedDays, String maxAmount, List<String> dateFormats,
        int payeeMax, int reasonMax) {
}

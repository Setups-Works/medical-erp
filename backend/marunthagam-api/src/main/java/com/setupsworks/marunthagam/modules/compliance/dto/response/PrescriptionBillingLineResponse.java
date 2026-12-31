package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

/** One medicine of the prescription as billing needs it: name and quantity only. */
@Schema(name = "PrescriptionBillingLine")
public record PrescriptionBillingLineResponse(int lineNo, String drugName, BigDecimal quantity) {
}

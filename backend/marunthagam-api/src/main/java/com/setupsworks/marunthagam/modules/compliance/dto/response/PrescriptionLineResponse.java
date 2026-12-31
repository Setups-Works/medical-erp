package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

/** One supply on the register: drug, quantity, manufacturer, batch and expiry (Rule 65(3)). */
@Schema(name = "RegisterLine")
public record PrescriptionLineResponse(int lineNo, String drugName, BigDecimal quantity, String manufacturer, String batchNo,
        LocalDate expiryDate) {
}

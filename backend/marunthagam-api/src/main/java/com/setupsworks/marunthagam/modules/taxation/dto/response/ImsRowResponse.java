package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ImsRow")
public record ImsRowResponse(String gstin, String supplier, String invoiceNo, LocalDate invoiceDate, String taxable,
        String tax, String action, String remarks) {
}

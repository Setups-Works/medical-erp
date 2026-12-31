package com.setupsworks.marunthagam.modules.accounting.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "YearCloseRequest")
public record CloseYearRequest(String note) {
}

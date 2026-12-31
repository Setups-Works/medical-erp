package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IssueView")
public record InvoiceIssueResponse(String code, String severity, Integer lineNo, String message) {
}

package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PrintDesignDocType")
public record PrintDocumentTypeResponse(String code, String label, List<PrintFieldResponse> fields) {
}

package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Gstr9Hsn")
public record Gstr9HsnResponse(String hsn, String rate, String qty, String taxable, String tax) {
}

package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Gstr3bRow")
public record Gstr3bRowResponse(String code, String label, String taxable, String igst, String cgst, String sgst,
        String cess) {
}

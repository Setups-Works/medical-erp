package com.setupsworks.marunthagam.modules.taxation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GstSection")
public record GstSectionResponse(String code, String label, long documents, String taxable, String igst, String cgst,
        String sgst, String cess) {
}

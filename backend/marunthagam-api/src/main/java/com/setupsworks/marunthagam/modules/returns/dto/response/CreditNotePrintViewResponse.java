package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CreditNotePrintView")
public record CreditNotePrintViewResponse(SalesCreditNoteDetailResponse note, CreditNotePrintSupplierResponse supplier, String customerAddress, List<CreditNotePrintLineResponse> lines, String headerLines,
        String terms, boolean practice, int printCount, int nextCopyNo, List<CreditNotePrintCopyResponse> history) {
}

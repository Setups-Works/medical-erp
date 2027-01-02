package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code trade}: what the wholesale paper adds (DOC-07); null on a retail bill. {@code bluetoothPrinter}: how the phone app reaches a receipt printer,
 * and {@code webAddress}: where the customer verifies the bill (MF-06). */
@Schema(name = "SalesPrintView")
public record SalesPrintViewResponse(SalesInvoiceDetailResponse invoice, SalesPrintLetterheadResponse letterhead, SalesPrintWordingResponse wording, String upiUri,
        SalesPrintEInvoiceResponse einvoice, PrintDesignResponse design, List<SalesPrintTemplateResponse> templates, String suggestedTemplate, String verifyToken,
        int printCount, int nextCopyNo, List<SalesPrintTaxRowResponse> taxSummary, List<SalesPrintCopyResponse> history, boolean practice,
        SalesPrintTradeResponse trade, PosBluetoothPrinterResponse bluetoothPrinter, String webAddress) {
}

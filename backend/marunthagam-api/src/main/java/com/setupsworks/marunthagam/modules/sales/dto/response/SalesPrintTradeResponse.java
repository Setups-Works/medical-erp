package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * {@code amount} on a line is quantity times rate, before discount and GST, so the lines add up to the sub total.
 * {@code freight} is always given; {@code charges} are the other kinds billed. {@code creditNotes} is the total of the posted
 * credit notes against this invoice and {@code payable} the invoice less them; the invoice's own total never changes.
 * {@code outstanding} and {@code dueBills} are null on an invoice posted before they were kept.
 */
@Schema(name = "SalesPrintTrade")
public record SalesPrintTradeResponse(String buyerCode, String buyerAddress, String buyerPincode, String buyerPhone, String buyerLicences,
        String placeOfSupply, String salesAgent, String salesAgentPhone, LocalDate dueDate, String orderNo, LocalDate orderDate,
        String transporter, String vehicleNo, String lrNo, LocalDate lrDate, Integer cases, String totalQty, int totalItems,
        List<SalesPrintTradeLineResponse> lines, List<String> gstRates, String freight, List<SalesPrintTradeChargeResponse> charges, String tcs, String creditNotes,
        String payable, String outstanding, Integer dueBills) {
}

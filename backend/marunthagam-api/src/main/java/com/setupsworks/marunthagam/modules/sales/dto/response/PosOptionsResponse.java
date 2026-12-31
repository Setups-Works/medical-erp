package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosOptions")
public record PosOptionsResponse(List<PosOptionResponse> branches, List<PosOptionResponse> tenders, boolean looseSale, boolean fefoOverride,
        String maxDiscountPct, String upiId, List<PosOptionResponse> genders, boolean convert, boolean manageServices,
        String safetyMode, boolean confirmSafety, String upiName, String healthConsent, PosBluetoothPrinterResponse bluetoothPrinter, List<PosPharmacistResponse> pharmacists, UUID myPharmacistId,
        List<PosCardTerminalResponse> cardTerminals) {
}

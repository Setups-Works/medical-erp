package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** One end of the transfer as the delivery challan prints it. */
@Schema(name = "StockTransferSite")
public record StockTransferSiteResponse(String branchName, String legalName, String gstin, String address, String stateCode) {
}

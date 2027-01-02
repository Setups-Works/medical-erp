package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One supplier of the expiring stock; {@code supplierId} / name are null for stock with no single supplier. */
@Schema(name = "ExpirySupplierLine")
public record ExpirySupplierLineResponse(UUID supplierId, String supplierName, String batches, String quantity,
        String value) {
}

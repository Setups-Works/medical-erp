package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import com.setupsworks.marunthagam.modules.sales.api.ReturnableBills;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * {@code credit}: the credit payment mode, when the business uses it and the person may see customers.
 * A list is null when the computer already holds it (same hash) and also when the person may not have it (hash "").
 */
@Schema(name = "OfflineExtras")
public record OfflineExtrasResponse(List<NumberSeriesFacade.DeviceSeries> series, List<OfflineCustomerResponse> customers, String customersHash,
        OfflineOptionResponse credit, ReturnableBills.Recent returns, String returnsHash) {
}

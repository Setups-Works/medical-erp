package com.setupsworks.marunthagam.modules.payment.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

@Schema(name = "CollectionAddBillsRequest")
public record AddCollectionBillsRequest(@NotEmpty @Valid List<CollectionBillRequest> invoices) {
}

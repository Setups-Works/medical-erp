package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What a counter bill adds: walk-in details, doctor, services (POS-26) and the state supplied to (GST-01). Any may be empty. */
@Schema(name = "DetailCounter")
public record SalesInvoiceCounterResponse(String mobile, Integer age, String gender, String address, String doctorName,
        String placeOfSupply, List<SalesInvoiceServiceLineResponse> services, String servicesTotal) {
}

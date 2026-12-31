package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the retailer's own record decides on the invoice. Any part may be null. */
@Schema(name = "SalesInvoiceQuoteBuyer")
public record SalesInvoiceQuoteBuyerResponse(String gstin, String licences, LocalDate licenceValidTo, String placeOfSupply,
        Integer creditDays, LocalDate dueDate, String salesmanName, String routeName, String priceListName) {
}

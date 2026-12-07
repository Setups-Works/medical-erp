/**
 * Retail POS and wholesale sales documents (Kamesh). Today the Retail dashboard (DSH-02), which reports every tile
 * as not available (invoices, collections and returns come with the billing pages, POS-xx), and the document masters
 * (DOC-04): salesmen, transporters, terms and conditions, narrations and payment modes, and held bills (POS-09).
 */
@org.springframework.modulith.ApplicationModule(id = "sales", allowedDependencies = { "audit::api", "catalog::api", "identity::api", "inventory::api", "party::api",
        "tenancy::api" })
package com.setupsworks.meno.modules.sales;

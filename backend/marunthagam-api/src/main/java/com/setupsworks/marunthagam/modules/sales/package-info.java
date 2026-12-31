/**
 * Retail POS and wholesale sales documents (Kamesh). Today the Retail dashboard (DSH-02), which reports every tile
 * as not available (invoices, collections and returns come with the billing pages, POS-xx), the document masters
 * (DOC-04): salesmen, transporters, terms and conditions, narrations and payment modes, held bills (POS-09) and the
 * read side of sales invoices (POS-20 list and details; billing, posting, credit notes and printing are not built).
 */
@org.springframework.modulith.ApplicationModule(id = "sales", allowedDependencies = { "approval::api", "audit::api", "catalog::api", "files::api", "identity::api", "inventory::api", "notification::api", "party::api", "platform::api", "pricing::api", "subscription::api", "sync::api",
        "tenancy::api" })
package com.setupsworks.marunthagam.modules.sales;

/**
 * Retail POS and wholesale sales documents (Kamesh). Today the Retail dashboard (DSH-02), which reports every tile
 * as not available (invoices, collections and returns come with the billing pages, POS-xx), the document masters
 * (DOC-04): salesmen, transporters, terms and conditions, narrations and payment modes, and the read side of sales
 * invoices (POS-20 list: tables and a paged list; billing, posting, credit notes and printing are not built).
 */
@org.springframework.modulith.ApplicationModule(id = "sales", allowedDependencies = { "audit::api" })
package com.setupsworks.meno.modules.sales;

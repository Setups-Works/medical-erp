/**
 * GST configuration today: the tenant's tax rates and HSN rates (GST-09) and invoice validation (GST-11). Calculation,
 * e-invoice and GSTR exports come later. Depends on tenancy (registrations list), audit (every write is recorded) and,
 * read-only for the invoice checks, purchase (invoice facts), catalog (medicine HSN) and party (GSTINs).
 */
@org.springframework.modulith.ApplicationModule(id = "taxation", allowedDependencies = { "approval::api", "audit::api", "catalog::api", "identity::api", "party::api", "purchase::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.taxation;

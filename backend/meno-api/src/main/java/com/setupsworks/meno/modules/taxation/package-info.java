/**
 * GST configuration today: the tenant's tax rates and HSN rates (GST-09). Calculation, e-invoice and GSTR exports come later.
 * Depends on tenancy (registrations list) and audit (every write is recorded).
 */
@org.springframework.modulith.ApplicationModule(id = "taxation", allowedDependencies = { "audit::api", "tenancy::api" })
package com.setupsworks.meno.modules.taxation;

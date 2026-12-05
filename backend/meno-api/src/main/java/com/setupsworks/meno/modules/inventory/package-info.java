/**
 * Stock: batches, movement ledger and balances (tables built; nothing posts stock yet). Today: the read side, the stock
 * overview (INV-10, RPT-04), the Inventory dashboard (DSH-04), the Expiry dashboard (INV-05) and the first stock writer,
 * Stock adjustment (INV-07).
 */
@org.springframework.modulith.ApplicationModule(id = "inventory", allowedDependencies = { "audit::api", "tenancy::api" })
package com.setupsworks.meno.modules.inventory;

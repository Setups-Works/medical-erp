/**
 * Stock: batches, movement ledger and balances (tables built; nothing posts stock yet). Today: the read side, the stock
 * overview (INV-10, RPT-04), the Inventory dashboard (DSH-04), the Expiry dashboard (INV-05) and the first stock writer,
 * Stock adjustment (INV-07), Low stock with reorder levels (INV-06), Stock valuation (INV-10) and Stock
 * reconciliation (INV-12, with its nightly job).
 */
@org.springframework.modulith.ApplicationModule(id = "inventory", allowedDependencies = { "approval::api", "audit::api", "catalog::api", "identity::api", "imports::api", "notification::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.inventory;

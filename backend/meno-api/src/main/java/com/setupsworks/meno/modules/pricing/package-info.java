/**
 * Prices, schemes and discounts (Kamesh). Today: the free-quantity scheme master (PRC-04, /wholesale/free-quantity).
 * The pricing engine, price lists and percentage / value schemes (PRC-05) come later.
 */
@org.springframework.modulith.ApplicationModule(id = "pricing", allowedDependencies = { "audit::api", "catalog::api", "taxation::api" })
package com.setupsworks.meno.modules.pricing;

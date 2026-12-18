/**
 * Prices, schemes and discounts (Kamesh). Today: the free-quantity scheme master (PRC-04, /wholesale/free-quantity).
 * The pricing engine, price lists and percentage / value schemes (PRC-05) come later; discount-cap policy evaluation
 * is built for PRC-06.
 */
@org.springframework.modulith.ApplicationModule(id = "pricing", allowedDependencies = {
        "audit::api", "catalog::api", "identity::api", "party::api", "taxation::api", "tenancy::api"
})
package com.setupsworks.meno.modules.pricing;

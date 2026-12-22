/**
 * Prices, schemes and discounts (Kamesh). Today: the free-quantity scheme master (PRC-04, /wholesale/free-quantity), the
 * trade schemes (PRC-05 / PRC-10 / WHS-08, /wholesale/schemes).
 * The pricing engine and price lists come later; discount-cap policy evaluation
 * is built for PRC-06.
 */
@org.springframework.modulith.ApplicationModule(id = "pricing", allowedDependencies = {
        "approval::api", "audit::api", "catalog::api", "identity::api", "party::api", "taxation::api", "tenancy::api"
})
package com.setupsworks.meno.modules.pricing;

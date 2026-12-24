/**
 * Online ordering between two businesses on Marunthagam (MKT-03): the link both agree to, which medicine is which, and the
 * order that is a purchase order on one side and a sales order on the other. The only module that acts as another
 * business, and only through a link that is active; see AGENTS.md here.
 */
@org.springframework.modulith.ApplicationModule(id = "trade", allowedDependencies = { "audit::api", "catalog::api",
        "identity::api", "party::api", "payment::api", "purchase::api", "sales::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.trade;

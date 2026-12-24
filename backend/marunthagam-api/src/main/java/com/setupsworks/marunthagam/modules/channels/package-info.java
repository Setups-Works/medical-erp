/** Online orders from the business's order page, WhatsApp, marketplaces and e-commerce (OMN-02..04, INT-06). */
@org.springframework.modulith.ApplicationModule(id = "channels", allowedDependencies = { "audit::api", "catalog::api", "files::api",
        "inventory::api", "notification::api", "sales::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.channels;

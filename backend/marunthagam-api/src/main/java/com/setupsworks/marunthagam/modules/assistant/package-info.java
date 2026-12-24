/** AI assistant (AIA-01..11): read-only questions over the business's own figures, through allowlisted tools. */
@org.springframework.modulith.ApplicationModule(id = "assistant", allowedDependencies = { "audit::api", "tenancy::api", "identity::api",
        "integrations::api", "subscription::api", "sales::api", "inventory::api", "catalog::api" })
package com.setupsworks.marunthagam.modules.assistant;

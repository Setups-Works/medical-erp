@org.springframework.modulith.ApplicationModule(id = "identity",
        allowedDependencies = { "tenancy::api", "notification::api", "audit::api", "subscription::api" })
package com.setupsworks.meno.modules.identity;

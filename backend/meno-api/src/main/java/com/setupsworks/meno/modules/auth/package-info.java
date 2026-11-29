@org.springframework.modulith.ApplicationModule(id = "auth",
        allowedDependencies = { "identity::api", "notification::api", "audit::api" })
package com.setupsworks.meno.modules.auth;

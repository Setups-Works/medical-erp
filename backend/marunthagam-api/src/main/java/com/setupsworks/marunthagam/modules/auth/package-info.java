@org.springframework.modulith.ApplicationModule(id = "auth",
        allowedDependencies = { "identity::api", "notification::api", "audit::api", "subscription::api" })
package com.setupsworks.marunthagam.modules.auth;

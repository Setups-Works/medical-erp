/** Device registration today (AUT-11); the offline push / pull protocol comes in P5 (Nitheesh). */
@org.springframework.modulith.ApplicationModule(id = "sync",
        allowedDependencies = { "audit::api", "notification::api", "platform::api", "tenancy::api", "subscription::api" })
package com.setupsworks.marunthagam.modules.sync;

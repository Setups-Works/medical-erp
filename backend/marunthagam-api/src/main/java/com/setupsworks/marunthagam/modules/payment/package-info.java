@org.springframework.modulith.ApplicationModule(id = "payment", allowedDependencies = { "approval::api", "audit::api", "identity::api", "platform::api",
        "notification::api", "party::api", "purchase::api", "returns::api", "sales::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.payment;

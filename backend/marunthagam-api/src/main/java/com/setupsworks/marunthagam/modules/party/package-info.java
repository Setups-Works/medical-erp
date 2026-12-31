/** Suppliers, customers, doctors (Kamesh). Today: GSTIN verification for the party and company forms (PTY-15). */
@org.springframework.modulith.ApplicationModule(id = "party",
        allowedDependencies = { "approval::api", "audit::api", "files::api", "identity::api", "imports::api", "integrations::api",
                "notification::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.party;

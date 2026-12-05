/** Suppliers, customers, doctors (Kamesh). Today: GSTIN verification for the party and company forms (PTY-15). */
@org.springframework.modulith.ApplicationModule(id = "party",
        allowedDependencies = { "audit::api", "imports::api", "integrations::api", "tenancy::api" })
package com.setupsworks.meno.modules.party;

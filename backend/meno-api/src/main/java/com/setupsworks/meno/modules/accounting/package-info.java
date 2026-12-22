/** Books of account (later phases). Today only the pure interest and TDS calculators in {@code accounting.api}. */
@org.springframework.modulith.ApplicationModule(id = "accounting", allowedDependencies = { "audit::api", "imports::api", "party::api", "payment::api", "purchase::api", "returns::api", "sales::api", "tenancy::api" })
package com.setupsworks.meno.modules.accounting;

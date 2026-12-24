/** Books of account (later phases). Today only the pure interest and TDS calculators in {@code accounting.api}. */
@org.springframework.modulith.ApplicationModule(id = "accounting", allowedDependencies = { "approval::api", "audit::api", "imports::api", "notification::api", "party::api", "payment::api", "purchase::api", "returns::api", "sales::api", "taxation::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.accounting;

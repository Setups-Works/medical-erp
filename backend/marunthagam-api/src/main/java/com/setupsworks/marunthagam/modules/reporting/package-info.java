/** Read-only reports (Nitheesh). Today: the supplier purchase register (RPT-03) and the shared CSV export (RPT-16). Never writes business tables. */
@org.springframework.modulith.ApplicationModule(id = "reporting",
        allowedDependencies = { "accounting::api", "approval::api", "audit::api", "catalog::api", "compliance::api", "files::api", "identity::api", "inventory::api", "notification::api", "party::api", "payment::api", "purchase::api", "returns::api", "sales::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.reporting;

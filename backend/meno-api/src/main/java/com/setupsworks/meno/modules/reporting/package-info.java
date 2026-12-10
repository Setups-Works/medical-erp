/** Read-only reports (Nitheesh). Today: the supplier purchase register (RPT-03). Never writes business tables. */
@org.springframework.modulith.ApplicationModule(id = "reporting",
        allowedDependencies = { "party::api", "purchase::api", "sales::api" })
package com.setupsworks.meno.modules.reporting;

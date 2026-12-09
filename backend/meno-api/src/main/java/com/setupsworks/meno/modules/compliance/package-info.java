/** Patient prescriptions and pharmacy compliance records. Restricted fields are encrypted before persistence. */
@org.springframework.modulith.ApplicationModule(allowedDependencies = { "audit::api", "catalog::api", "identity::api", "tenancy::api" })
package com.setupsworks.meno.modules.compliance;

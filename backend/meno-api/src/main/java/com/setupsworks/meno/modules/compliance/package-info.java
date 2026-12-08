/**
 * Pharmacy compliance (Kamesh). Today: the Doctor master (PTY-05, PTY-32) and the banned / recalled drug list (CAT-12, CMP-06). Prescriptions, schedule registers and licence
 * checks come later, and only from rules confirmed in docs/compliance/COMPLIANCE.md.
 */
@org.springframework.modulith.ApplicationModule(id = "compliance", allowedDependencies = { "audit::api", "catalog::api", "tenancy::api" })
package com.setupsworks.meno.modules.compliance;

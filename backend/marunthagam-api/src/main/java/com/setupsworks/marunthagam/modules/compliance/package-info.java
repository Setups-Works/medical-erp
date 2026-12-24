/**
 * Pharmacy compliance (Kamesh). Today: patient prescriptions (CMP-03, SEC-17), the Doctor master (PTY-05, PTY-32), the Pharmacist master (CMP-04), the banned / recalled drug list (CAT-12, CMP-06) and NPPA ceiling prices (CMP-12). Schedule registers and licence
 * checks come later, and only from rules confirmed in docs/compliance/COMPLIANCE.md.
 */
@org.springframework.modulith.ApplicationModule(id = "compliance", allowedDependencies = { "audit::api", "catalog::api", "identity::api", "inventory::api", "party::api", "sales::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.compliance;

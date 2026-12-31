/**
 * Hospital pharmacy and programs that send prescriptions (INT-07, INT-08, INT-09, INT-13, INT-14): admissions, ward
 * indents, the bills of an admission, the consolidated IP bill, payers and claims, and received e-prescriptions. Bills
 * and returns are made in sales; this module never changes stock. Nothing depends on it.
 */
@org.springframework.modulith.ApplicationModule(id = "hospital", allowedDependencies = { "audit::api", "identity::api", "sales::api" })
package com.setupsworks.marunthagam.modules.hospital;

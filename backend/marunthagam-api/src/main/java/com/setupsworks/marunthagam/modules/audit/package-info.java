/**
 * Append-only audit trail (PLT-12): other modules record writes and sign-ins through {@code audit::api}
 * ({@link com.setupsworks.marunthagam.modules.audit.api.AuditRecorder}); the Audit report (/reports/audit) reads it.
 */
@org.springframework.modulith.ApplicationModule(id = "audit", allowedDependencies = {})
package com.setupsworks.marunthagam.modules.audit;

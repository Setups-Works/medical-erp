package com.setupsworks.meno.modules.audit.api;

/**
 * Writes an entry to the append-only audit trail (root AGENTS.md rule 10). Call it inside the business transaction,
 * so the entry and the change commit or roll back together.
 */
public interface AuditRecorder {

    void record(AuditEvent event);
}

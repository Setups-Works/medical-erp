package com.setupsworks.marunthagam.modules.audit.api;

/**
 * Writes an entry to the append-only audit trail (root AGENTS.md rule 10). Call it inside the business transaction,
 * so the entry and the change commit or roll back together.
 */
public interface AuditRecorder {

    void record(AuditEvent event);

    /**
     * Writes many entries in one go (a bulk change records one per medicine). Same rules as {@link #record}; the
     * default writes them one by one, the audit module's own implementation batches the insert.
     */
    default void recordAll(java.util.List<AuditEvent> events) {
        events.forEach(this::record);
    }
}

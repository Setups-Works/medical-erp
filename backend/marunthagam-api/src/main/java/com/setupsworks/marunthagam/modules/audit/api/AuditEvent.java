package com.setupsworks.marunthagam.modules.audit.api;

import java.util.Objects;
import java.util.UUID;

/**
 * One thing to write to the audit trail. {@code summary} is a short sentence a pharmacy owner can read ("Changed
 * Priya's roles"); keep secrets and contact details out of it. {@code before} / {@code after} hold the changed
 * values, as a map or a record (turned into JSON fields); the recorder masks secrets and personal details in them. {@code tenantId} / {@code userId} are null to
 * take them from the signed-in request; set them only where there is no tenant yet (sign-in).
 */
public record AuditEvent(AuditAction action, AuditEntity entityType, String entityId, String summary,
        Object before, Object after, UUID tenantId, UUID userId) {

    public AuditEvent {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(entityType, "entityType");
        Objects.requireNonNull(summary, "summary");
    }

    public static AuditEvent of(AuditAction action, AuditEntity entityType, Object entityId, String summary) {
        return new AuditEvent(action, entityType, entityId == null ? null : entityId.toString(), summary, null, null,
                null, null);
    }

    public AuditEvent before(Object values) {
        return new AuditEvent(action, entityType, entityId, summary, values, after, tenantId, userId);
    }

    public AuditEvent after(Object values) {
        return new AuditEvent(action, entityType, entityId, summary, before, values, tenantId, userId);
    }

    /** For calls that run before a tenant is in the request (sign-in, password reset by link). */
    public AuditEvent by(UUID tenantId, UUID userId) {
        return new AuditEvent(action, entityType, entityId, summary, before, after, tenantId, userId);
    }
}

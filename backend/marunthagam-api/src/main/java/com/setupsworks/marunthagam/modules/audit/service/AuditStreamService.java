package com.setupsworks.marunthagam.modules.audit.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.PublicUrlGuard;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditStreamStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditStreamStore.Endpoint;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The places a business streams its audit entries to (ADM-18, "Audit logs" page): add, edit, stop, rotate the signing
 * secret, remove. Needs {@code audit.stream.manage}. The signing secret is derived, never stored, and shown once. A
 * new endpoint starts at the chain's current end (older entries come through the export). Every change is audited.
 */
@Service
public class AuditStreamService {

    public static final String MANAGE = "audit.stream.manage";

    public record AuditStreamView(UUID id, String label, String url, boolean enabled, int failures, long deliveredUpTo,
            Instant lastDeliveredAt, String lastStatus, Instant nextAttemptAt, int secretVersion) {
    }

    /** {@code secret} is shown once; Marunthagam can derive it again for signing but never lists it. */
    public record AuditStreamCreated(AuditStreamView endpoint, String secret) {
    }

    public record AuditStreamInput(String label, String url, Boolean enabled) {
    }

    private final AuditStreamStore store;
    private final AuditChainStore chain;
    private final AuditKeys keys;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final boolean allowInsecure;

    AuditStreamService(AuditStreamStore store, AuditChainStore chain, AuditKeys keys, PermissionChecker permissions,
            AuditRecorder audit, @Value("${meno.audit.stream.allow-insecure:false}") boolean allowInsecure) {
        this.store = store;
        this.chain = chain;
        this.keys = keys;
        this.permissions = permissions;
        this.audit = audit;
        this.allowInsecure = allowInsecure;
    }

    @Transactional(readOnly = true)
    public List<AuditStreamView> list() {
        permissions.require(MANAGE);
        return store.list(TenantContext.requireTenantId()).stream().map(AuditStreamService::view).toList();
    }

    @Transactional
    public AuditStreamCreated create(AuditStreamInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        requireKey();
        String label = clean(in.label());
        String url = checkedUrl(in.url());
        if (store.labelTaken(tenantId, label, null)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "AUDIT_STREAM_LABEL_TAKEN",
                    "You already have a stream with that name.");
        }
        UUID id = Uuids.v7();
        long start = chain.head(tenantId).map(AuditChainStore.Head::seq).orElse(0L);
        store.insert(tenantId, id, label, url, keys.keyId(), start, TenantContext.userId().orElse(null));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.AUDIT_STREAM, id,
                "Started streaming the audit log to " + label).after(Map.of("label", label, "url", url)));
        Endpoint saved = store.find(tenantId, id).orElseThrow();
        return new AuditStreamCreated(view(saved), secret(saved));
    }

    @Transactional
    public AuditStreamView update(UUID id, AuditStreamInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Endpoint before = find(tenantId, id);
        String label = clean(in.label());
        String url = checkedUrl(in.url());
        boolean enabled = in.enabled() == null || in.enabled();
        if (store.labelTaken(tenantId, label, id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "AUDIT_STREAM_LABEL_TAKEN",
                    "You already have a stream with that name.");
        }
        store.update(tenantId, id, label, url, enabled, TenantContext.userId().orElse(null));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.AUDIT_STREAM, id,
                "Changed the audit stream " + label)
                .before(Map.of("label", before.label(), "url", before.url(), "enabled", before.enabled()))
                .after(Map.of("label", label, "url", url, "enabled", enabled)));
        return view(find(tenantId, id));
    }

    @Transactional
    public AuditStreamCreated rotateSecret(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        requireKey();
        Endpoint before = find(tenantId, id);
        store.rotate(tenantId, id, keys.keyId(), TenantContext.userId().orElse(null));
        audit.record(AuditEvent.of(AuditAction.RESET, AuditEntity.AUDIT_STREAM, id,
                "Made a new signing secret for the audit stream " + before.label()));
        Endpoint saved = find(tenantId, id);
        return new AuditStreamCreated(view(saved), secret(saved));
    }

    @Transactional
    public void delete(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Endpoint before = find(tenantId, id);
        store.delete(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.AUDIT_STREAM, id,
                "Stopped streaming the audit log to " + before.label()).before(Map.of("label", before.label(),
                "url", before.url())));
    }

    /** The signing secret of an endpoint, from the server key (the same one the delivery job signs with). */
    String secret(Endpoint e) {
        return "whsec_" + AuditKeys.hex(secretBytes(e));
    }

    byte[] secretBytes(Endpoint e) {
        return keys.derive(e.keyId(), "stream", e.tenantId() + "|" + e.id() + "|" + e.secretVersion())
                .orElseThrow(() -> new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "AUDIT_STREAM_NOT_CONFIGURED",
                        "Streaming isn't set up on this server. Contact your administrator."));
    }

    boolean allowInsecure() {
        return allowInsecure;
    }

    private Endpoint find(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "AUDIT_STREAM_NOT_FOUND", "That stream doesn't exist."));
    }

    private void requireKey() {
        if (!keys.available()) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "AUDIT_STREAM_NOT_CONFIGURED",
                    "Streaming isn't set up on this server. Contact your administrator.");
        }
    }

    private String checkedUrl(String url) {
        String problem = PublicUrlGuard.problem(url, allowInsecure);
        if (problem != null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "AUDIT_STREAM_URL_INVALID", problem);
        }
        return url.trim();
    }

    private static String clean(String label) {
        return label.trim();
    }

    private static AuditStreamView view(Endpoint e) {
        return new AuditStreamView(e.id(), e.label(), e.url(), e.enabled(), e.failures(), e.lastSeq(),
                e.lastDeliveredAt(), e.lastStatus(), e.nextAttemptAt(), e.secretVersion());
    }
}

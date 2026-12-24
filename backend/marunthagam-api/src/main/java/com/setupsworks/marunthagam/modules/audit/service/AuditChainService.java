package com.setupsworks.marunthagam.modules.audit.service;

import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore.Anchor;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore.Break;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore.Head;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tamper-evident audit log (SEC-01, ADR-0016): proves the entries of one business were not changed, removed or
 * inserted behind the application's back. {@link #check} recomputes every link of the chain and compares the signed
 * daily anchors with it; the nightly job and the "Verify records" button both use it. Read-only (needs
 * {@code audit.log.view}); the job stores the latest result, a manual check only answers.
 */
@Service
public class AuditChainService {

    /** The signed text of an anchor; the anchor job and the check must build it the same way. */
    static String anchorMessage(UUID tenantId, java.time.LocalDate day, long seq, byte[] headHash) {
        return "meno-audit-anchor-v1|" + tenantId + "|" + day + "|" + seq + "|" + AuditKeys.hex(headHash);
    }

    /** {@code ok} false carries the first problem found, in words for the owner; {@code brokenSeq} points at it. */
    public record AuditIntegrity(Instant checkedAt, boolean ok, long rowsChecked, int anchorsChecked, boolean anchorsSigned,
            Long brokenSeq, String reason) {
    }

    /** What the Audit logs page shows about the chain: size, anchors, and the nightly check's latest answer. */
    public record AuditIntegrityStatus(long chainedEntries, Long lastSeq, int anchors, boolean signingConfigured,
            AuditIntegrity lastCheck) {
    }

    private final AuditChainStore store;
    private final AuditKeys keys;
    private final PermissionChecker permissions;
    private final Clock clock;

    AuditChainService(AuditChainStore store, AuditKeys keys, PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.keys = keys;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AuditIntegrityStatus status() {
        permissions.require(AuditReportService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Optional<Head> head = store.head(tenantId);
        AuditIntegrity last = store.latestCheck(tenantId).map(c -> new AuditIntegrity(c.checkedAt(), c.ok(), c.rowsChecked(),
                c.anchorsChecked(), keys.available(), c.brokenSeq(), c.reason())).orElse(null);
        return new AuditIntegrityStatus(store.chainedRows(tenantId), head.map(Head::seq).orElse(null),
                store.anchors(tenantId).size(), keys.available(), last);
    }

    @Transactional(readOnly = true)
    public AuditIntegrity verifyNow() {
        permissions.require(AuditReportService.VIEW);
        return check(TenantContext.requireTenantId());
    }

    /** The whole check for one business; no permission test, the caller (controller path or job) has done its own. */
    public AuditIntegrity check(UUID tenantId) {
        Instant now = clock.instant();
        Optional<Head> head = store.head(tenantId);
        if (head.isEmpty()) {
            return new AuditIntegrity(now, true, 0, 0, keys.available(), null, null);
        }
        long rows = store.chainedRows(tenantId);
        Optional<Break> broken = store.firstBreak(tenantId);
        if (broken.isPresent()) {
            return failed(now, rows, 0, broken.get().seq(), switch (broken.get().reason()) {
                case "GAP" -> "Entry " + broken.get().seq() + " doesn't follow the one before it: an entry is missing "
                        + "or was added.";
                case "LINK" -> "Entry " + broken.get().seq() + " isn't linked to the one before it.";
                default -> "Entry " + broken.get().seq() + " was changed after it was written.";
            });
        }
        if (rows < head.get().seq()) {
            return failed(now, rows, 0, rows + 1, "Entries after number " + rows + " are missing.");
        }
        if (!store.hashAt(tenantId, head.get().seq()).map(h -> MessageDigest.isEqual(h, head.get().hash()))
                .orElse(false)) {
            return failed(now, rows, 0, head.get().seq(), "The newest entry doesn't match the chain's head.");
        }
        List<Anchor> anchors = store.anchors(tenantId);
        boolean signed = true;
        for (Anchor a : anchors) {
            if (!store.hashAt(tenantId, a.lastSeq()).map(h -> MessageDigest.isEqual(h, a.headHash())).orElse(false)) {
                return failed(now, rows, anchors.size(), a.lastSeq(), "The entries up to number " + a.lastSeq()
                        + " no longer match the signed anchor of " + a.anchoredOn() + ".");
            }
            Optional<byte[]> key = keys.derive(a.kid(), "anchor", tenantId.toString());
            if (key.isEmpty()) {
                signed = false;
            } else if (!MessageDigest.isEqual(AuditKeys.hmac(key.get(),
                    anchorMessage(tenantId, a.anchoredOn(), a.lastSeq(), a.headHash())), a.signature())) {
                return failed(now, rows, anchors.size(), a.lastSeq(), "The signed anchor of " + a.anchoredOn()
                        + " has a wrong signature.");
            }
        }
        return new AuditIntegrity(now, true, rows, anchors.size(), signed, null, null);
    }

    private AuditIntegrity failed(Instant now, long rows, int anchors, long seq, String reason) {
        return new AuditIntegrity(now, false, rows, anchors, keys.available(), seq, reason);
    }
}

package com.setupsworks.marunthagam.modules.audit.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore.Anchor;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore.Check;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Nightly (SEC-01): signs the head of every business's audit chain once a day (anchor), then verifies the chain and
 * keeps the answer for the Audit logs page. A break is logged at ERROR with the marker {@code AUDIT_CHAIN_BREAK},
 * which the alert rules turn into an S1 (runbook chain-break). Without a signing key nothing is anchored, but the
 * chain is still verified. Safe on several instances: an anchor exists once per business and day.
 */
@Component
public class AuditAnchorJob {

    private static final Logger log = LoggerFactory.getLogger(AuditAnchorJob.class);

    private final AuditChainStore store;
    private final AuditChainService chain;
    private final AuditKeys keys;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final boolean enabled;

    AuditAnchorJob(AuditChainStore store, AuditChainService chain, AuditKeys keys,
            PlatformTransactionManager transactions, Clock clock, @Value("${meno.audit.chain.enabled:true}") boolean enabled) {
        this.store = store;
        this.chain = chain;
        this.keys = keys;
        this.tx = new TransactionTemplate(transactions);
        this.clock = clock;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${meno.audit.chain.cron:0 10 0 * * *}", zone = "UTC")
    void scheduled() {
        if (enabled) {
            run();
        }
    }

    /** Anchors and verifies every business; returns how many chains failed. One business failing never stops the rest. */
    public int run() {
        List<UUID> tenants = TenantContext.callAsSystem(() -> tx.execute(s -> store.tenantsWithChain()));
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        int broken = 0;
        for (UUID tenantId : tenants == null ? List.<UUID>of() : tenants) {
            try {
                broken += TenantContext.callAs(tenantId, null, () -> tx.execute(s -> one(tenantId, today)));
            } catch (RuntimeException e) {
                log.error("Audit chain job failed for one business; the others continue", e);
            }
        }
        return broken;
    }

    private int one(UUID tenantId, LocalDate today) {
        if (keys.available() && !store.anchorExists(tenantId, today)) {
            store.head(tenantId).ifPresent(head -> {
                byte[] key = keys.derive(keys.keyId(), "anchor", tenantId.toString()).orElseThrow();
                byte[] signature = AuditKeys.hmac(key,
                        AuditChainService.anchorMessage(tenantId, today, head.seq(), head.hash()));
                store.insertAnchor(new Anchor(Uuids.v7(), tenantId, today, head.seq(), head.hash(), keys.keyId(),
                        signature));
            });
        }
        AuditChainService.AuditIntegrity result = chain.check(tenantId);
        store.saveCheck(tenantId, new Check(result.checkedAt(), result.ok(), result.rowsChecked(),
                result.anchorsChecked(), result.brokenSeq(), result.reason()));
        if (!result.ok()) {
            log.error("AUDIT_CHAIN_BREAK tenant={} entry={} reason={}", tenantId, result.brokenSeq(), result.reason());
            return 1;
        }
        return 0;
    }
}

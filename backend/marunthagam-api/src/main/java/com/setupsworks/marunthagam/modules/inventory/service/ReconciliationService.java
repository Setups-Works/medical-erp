package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.StockReconciliationFailed;
import com.setupsworks.marunthagam.modules.inventory.domain.ReconciliationRules;
import com.setupsworks.marunthagam.modules.inventory.domain.ReconciliationView;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationStore;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationStore.Counts;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationStore.Run;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock reconciliation (/inventory/reconciliation, INV-12): the ledger is the truth, {@code stock_balance} is a cache, so
 * per batch the two must agree. The drift list is computed live; a run records only the counts. View needs
 * {@code inventory.reconciliation.view}, running now needs {@code inventory.reconciliation.run}; the nightly job runs
 * {@link #runScheduled} for each tenant as that tenant. Reconciliation only REPORTS drift: it never repairs a balance
 * (a repair would be a stock change, which needs its own approved adjustment). "Actual vs counted stock" needs the
 * stock count (INV-09), which is not built.
 */
@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    public static final String VIEW = "inventory.reconciliation.view";
    public static final String RUN = "inventory.reconciliation.run";

    static final String MANUAL = "MANUAL";
    static final String SCHEDULED = "SCHEDULED";

    private final ReconciliationStore store;
    private final StockStore stock;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ReconciliationService(ReconciliationStore store, StockStore stock, PermissionChecker permissions,
            AuditRecorder audit, AuditPeople people, ApplicationEventPublisher events, Clock clock) {
        this.store = store;
        this.stock = stock;
        this.permissions = permissions;
        this.audit = audit;
        this.people = people;
        this.events = events;
        this.clock = clock;
    }

    /** {@code difference} = balance minus ledger, signed 4-decimal text. */
    public record DriftLine(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo,
            UUID branchId, String branchName, String balanceQty, String ledgerQty, String difference) {
    }

    /** {@code lastRunAt} / {@code lastRunStatus} are null until a run exists. */
    public record ReconciliationSummary(long batchesChecked, long driftCount, Instant lastRunAt,
            String lastRunStatus) {
    }

    /** API_GUIDELINES.md page envelope plus the summary. */
    public record ReconciliationPage(ReconciliationSummary summary, List<DriftLine> items, int page, int size,
            long totalItems, int totalPages) {
    }

    /** {@code trigger} MANUAL or SCHEDULED; {@code status} CLEAN or DRIFT; the requester is null for a scheduled run. */
    public record ReconciliationRun(UUID id, String trigger, String status, int batchesChecked, int driftCount,
            Instant startedAt, Instant finishedAt, UUID requestedBy, String requestedByName) {
    }

    public record ReconciliationRunPage(List<ReconciliationRun> items, int page, int size, long totalItems,
            int totalPages) {
    }

    @Transactional(readOnly = true)
    public ReconciliationPage overview(UUID branchId, ReconciliationView view, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        Counts counts = store.counts(tenantId, branchId);
        Optional<Run> last = store.latestRun(tenantId);
        long total = view == ReconciliationView.ALL ? counts.batchesChecked() : counts.driftCount();
        long offset = (long) page * size;
        List<DriftLine> rows = offset >= total ? List.of()
                : store.rows(tenantId, branchId, view, (int) offset, size).stream().map(ReconciliationService::line)
                        .toList();
        return new ReconciliationPage(new ReconciliationSummary(counts.batchesChecked(), counts.driftCount(),
                last.map(Run::finishedAt).orElse(null), last.map(Run::status).orElse(null)), rows, page, size,
                total, StockService.pages(total, size));
    }

    @Transactional(readOnly = true)
    public ReconciliationRunPage runs(int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        long total = store.countRuns(tenantId);
        long offset = (long) page * size;
        Map<UUID, String> names = people.names(tenantId);
        List<ReconciliationRun> rows = offset >= total ? List.of()
                : store.runs(tenantId, (int) offset, size).stream().map(r -> run(r, names)).toList();
        return new ReconciliationRunPage(rows, page, size, total, StockService.pages(total, size));
    }

    /** Checks the whole tenant now and records the run. */
    @Transactional
    public ReconciliationRun runNow() {
        permissions.require(RUN);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        Run run = record(tenantId, MANUAL, userId);
        return run(run, people.names(tenantId));
    }

    /**
     * The nightly run for the tenant in {@link TenantContext}. Empty when another instance is already checking this
     * tenant. Publishes {@link StockReconciliationFailed} when it finds drift.
     */
    @Transactional
    public Optional<ReconciliationRun> runScheduled() {
        UUID tenantId = TenantContext.requireTenantId();
        if (!store.tryRunLock(tenantId)) {
            return Optional.empty();
        }
        Run run = record(tenantId, SCHEDULED, null);
        if (run.driftCount() > 0) {
            log.warn("stock reconciliation found {} drifting batches for tenant {} (run {})", run.driftCount(),
                    tenantId, run.id());
            events.publishEvent(new StockReconciliationFailed(tenantId, run.id(), run.driftCount(),
                    run.batchesChecked(), run.finishedAt()));
        }
        return Optional.of(run(run, Map.of()));
    }

    private Run record(UUID tenantId, String trigger, UUID requestedBy) {
        Instant started = clock.instant();
        Counts counts = store.counts(tenantId, null);
        Instant finished = clock.instant();
        UUID id = store.newRunId();
        String status = ReconciliationRules.status(counts.driftCount());
        store.insertRun(tenantId, id, trigger, status, counts, started, finished, requestedBy);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("trigger", trigger);
        after.put("status", status);
        after.put("batchesChecked", counts.batchesChecked());
        after.put("driftCount", counts.driftCount());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_RECONCILIATION, id,
                "Ran stock reconciliation (" + (trigger.equals(MANUAL) ? "manual" : "nightly") + "): "
                        + counts.driftCount() + " of " + counts.batchesChecked() + " batches drift").after(after));
        return new Run(id, trigger, status, (int) counts.batchesChecked(), (int) counts.driftCount(), started,
                finished, requestedBy);
    }

    private static DriftLine line(ReconciliationStore.DriftRow r) {
        return new DriftLine(r.batchId(), r.itemId(), r.itemCode(), r.itemName(), r.batchNo(), r.branchId(),
                r.branchName(), StockRules.text(r.balanceQty()), StockRules.text(r.ledgerQty()),
                StockRules.text(ReconciliationRules.difference(r.balanceQty(), r.ledgerQty())));
    }

    private static ReconciliationRun run(Run r, Map<UUID, String> names) {
        return new ReconciliationRun(r.id(), r.triggerKind(), r.status(), r.batchesChecked(), r.driftCount(),
                r.startedAt(), r.finishedAt(), r.requestedBy(),
                r.requestedBy() == null ? null : names.get(r.requestedBy()));
    }
}

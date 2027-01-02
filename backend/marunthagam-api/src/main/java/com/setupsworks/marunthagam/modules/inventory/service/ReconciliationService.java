package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.StockReconciliationFailed;
import com.setupsworks.marunthagam.modules.inventory.domain.ReconciliationRules;
import com.setupsworks.marunthagam.modules.inventory.domain.StockReconciliationRun;
import com.setupsworks.marunthagam.modules.inventory.dto.request.ReconciliationView;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationRunPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationRunResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.ReconciliationMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationQueries.Counts;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockReconciliationRunRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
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

    public static final String RUN = "inventory.reconciliation.run";

    static final String MANUAL = "MANUAL";
    static final String SCHEDULED = "SCHEDULED";

    private final StockReconciliationRunRepository runs;
    private final ReconciliationQueries store;
    private final StockQueries stock;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final ReconciliationMapper mapper;

    ReconciliationService(StockReconciliationRunRepository runs, ReconciliationQueries store, StockQueries stock, AuditRecorder audit, AuditPeople people, ApplicationEventPublisher events, Clock clock, ReconciliationMapper mapper) {
        this.mapper = mapper;
        this.runs = runs;
        this.store = store;
        this.stock = stock;
        this.audit = audit;
        this.people = people;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ReconciliationPageResponse overview(UUID branchId, ReconciliationView view, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        Counts counts = store.counts(tenantId, branchId);
        Optional<StockReconciliationRun> last = runs.findFirstByTenantIdOrderByStartedAtDescIdDesc(tenantId);
        long total = view == ReconciliationView.ALL ? counts.batchesChecked() : counts.driftCount();
        long offset = (long) page * size;
        List<ReconciliationLineResponse> rows = offset >= total ? List.of()
                : store.rows(tenantId, branchId, view, (int) offset, size).stream().map(this::line)
                        .toList();
        return new ReconciliationPageResponse(new ReconciliationSummaryResponse(counts.batchesChecked(), counts.driftCount(),
                last.map(StockReconciliationRun::getFinishedAt).orElse(null), last.map(StockReconciliationRun::getStatus).orElse(null)), rows, page, size,
                total, StockService.pages(total, size));
    }

    @Transactional(readOnly = true)
    public ReconciliationRunPageResponse runs(int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        long total = runs.countByTenantId(tenantId);
        long offset = (long) page * size;
        Map<UUID, String> names = people.names(tenantId);
        List<ReconciliationRunResponse> rows = offset >= total ? List.of()
                : runs.findByTenantIdOrderByStartedAtDescIdDesc(tenantId, PageRequest.of(page, size)).stream().map(r -> run(r, names)).toList();
        return new ReconciliationRunPageResponse(rows, page, size, total, StockService.pages(total, size));
    }

    /** Checks the whole tenant now and records the run. */
    @Transactional
    public ReconciliationRunResponse runNow() {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        StockReconciliationRun run = record(tenantId, MANUAL, userId);
        return run(run, people.names(tenantId));
    }

    /**
     * The nightly run for the tenant in {@link TenantContext}. Empty when another instance is already checking this
     * tenant. Publishes {@link StockReconciliationFailed} when it finds drift.
     */
    @Transactional
    public Optional<ReconciliationRunResponse> runScheduled() {
        UUID tenantId = TenantContext.requireTenantId();
        if (!store.tryRunLock(tenantId)) {
            return Optional.empty();
        }
        StockReconciliationRun run = record(tenantId, SCHEDULED, null);
        if (run.getDriftCount() > 0) {
            log.warn("stock reconciliation found {} drifting batches for tenant {} (run {})", run.getDriftCount(),
                    tenantId, run.getId());
            events.publishEvent(new StockReconciliationFailed(tenantId, run.getId(), run.getDriftCount(),
                    run.getBatchesChecked(), run.getFinishedAt()));
        }
        return Optional.of(run(run, Map.of()));
    }

    private StockReconciliationRun record(UUID tenantId, String trigger, UUID requestedBy) {
        Instant started = clock.instant();
        Counts counts = store.counts(tenantId, null);
        Instant finished = clock.instant();
        String status = ReconciliationRules.status(counts.driftCount());
        StockReconciliationRun run = runs.save(new StockReconciliationRun(tenantId, trigger, status, (int) counts.batchesChecked(),
                (int) counts.driftCount(), started, finished, requestedBy, requestedBy, finished));
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("trigger", trigger);
        after.put("status", status);
        after.put("batchesChecked", counts.batchesChecked());
        after.put("driftCount", counts.driftCount());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_RECONCILIATION, run.getId(),
                "Ran stock reconciliation (" + (trigger.equals(MANUAL) ? "manual" : "nightly") + "): "
                        + counts.driftCount() + " of " + counts.batchesChecked() + " batches drift").after(after));
        return run;
    }

    private ReconciliationLineResponse line(ReconciliationQueries.DriftRow r) {
        return mapper.toLine(r, ReconciliationRules.difference(r.balanceQty(), r.ledgerQty()));
    }

    private ReconciliationRunResponse run(StockReconciliationRun r, Map<UUID, String> names) {
        return mapper.toRun(r, r.getRequestedBy() == null ? null : names.get(r.getRequestedBy()));
    }
}

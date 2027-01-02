package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchCategory;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatus;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatusRules;
import com.setupsworks.marunthagam.modules.inventory.domain.StockBatch;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchStatusFilter;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchStatusRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchMovementPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchMovementResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchRecallLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchRecallPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.SameBatchResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.BatchMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchDetailQueries.Batch;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchDetailQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchRecallQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockBatchRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Batches (/inventory/batches/[id] and /inventory/recalls): one batch's facts and stock (INV-01), its movement ledger
 * (INV-02), blocking, recalling or releasing it (INV-20), its category (IJX-03), and every blocked and recalled batch.
 * A status change applies to the same batch (medicine, batch number, expiry date) in every branch. No stock moves.
 */
@Service
public class BatchService {

    private final StockBatchRepository batches;
    private final BatchCategoryRepository categories;
    private final BatchDetailQueries store;
    private final BatchRecallQueries recalls;
    private final StockQueries stock;
    private final InventoryProperties properties;
    private final AuditRecorder audit;
    private final Clock clock;
    private final BatchMapper mapper;

    BatchService(StockBatchRepository batches, BatchCategoryRepository categories, BatchDetailQueries store, BatchRecallQueries recalls,
            StockQueries stock, InventoryProperties properties, AuditRecorder audit, Clock clock, BatchMapper mapper) {
        this.batches = batches;
        this.categories = categories;
        this.store = store;
        this.recalls = recalls;
        this.stock = stock;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public BatchDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, batch(tenantId, id));
    }

    @Transactional(readOnly = true)
    public BatchMovementPageResponse movements(UUID id, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        batch(tenantId, id);
        long total = store.countMovements(tenantId, id);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<BatchMovementResponse> rows = offset >= total ? List.of()
                : store.movements(tenantId, id, (int) offset, size).stream().map(mapper::toMovement).toList();
        return new BatchMovementPageResponse(rows, page, size, total, StockService.pages(total, size));
    }

    /** Every blocked and recalled batch of the tenant, branch by branch, with what is still on hand. */
    @Transactional(readOnly = true)
    public BatchRecallPageResponse recalls(String q, UUID branchId, BatchStatusFilter status, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        if (status == BatchStatusFilter.ACTIVE) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_BATCH_STATUS_INVALID",
                    "Choose Blocked or Recalled.");
        }
        String search = StockService.search(q);
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        BatchStatus only = status == null ? null : BatchStatus.valueOf(status.name());
        LocalDate today = StockRules.today(clock);
        BatchRecallQueries.Totals totals = recalls.totals(tenantId, only, branchId, search);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<BatchRecallLineResponse> rows = offset >= totals.batchCount() ? List.of()
                : recalls.page(tenantId, only, branchId, search, (int) offset, size).stream()
                        .map(r -> mapper.toRecall(r, StockRules.expiryState(r.expiryDate(), today, properties.nearExpiryDays())))
                        .toList();
        return new BatchRecallPageResponse(rows, page, size, totals.batchCount(), StockService.pages(totals.batchCount(), size),
                StockRules.text(totals.qty()));
    }

    @Transactional
    public BatchDetailResponse changeStatus(UUID id, BatchStatusRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Batch shown = batch(tenantId, id);
        BatchStatus to = parse(request.status());
        String why = request.reason() == null ? "" : request.reason().trim().replaceAll("\\s+", " ");
        if (why.length() < BatchStatusRules.REASON_MIN || why.length() > BatchStatusRules.REASON_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_BATCH_REASON_INVALID", "Give a reason of "
                    + BatchStatusRules.REASON_MIN + " to " + BatchStatusRules.REASON_MAX + " characters.");
        }
        Map<UUID, StockBatch> same = batches.findSameForUpdate(tenantId, shown.itemId(), shown.batchNo(), shown.expiryDate())
                .stream().collect(Collectors.toMap(StockBatch::getId, b -> b));
        StockBatch current = same.get(id);
        requireVersion(current, version);
        if (!BatchStatusRules.allowed(BatchStatus.valueOf(current.getStatus()), to)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_BATCH_STATUS_NOT_ALLOWED",
                    "A " + word(current.getStatus()) + " batch can't be made " + word(to.name()) + ".");
        }
        Instant now = clock.instant();
        // Elsewhere, only rows that may make the same move are changed: releasing a block never touches a row that is
        // already active, and blocking never turns a recalled row into a block.
        for (Batch b : store.sameBatch(tenantId, shown)) {
            if (!same.containsKey(b.id()) || !BatchStatusRules.allowed(BatchStatus.valueOf(b.status()), to)) {
                continue;
            }
            same.get(b.id()).changeStatus(to, why, TenantContext.userId().orElse(null), now);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH, b.id(),
                    verb(to) + " batch " + b.batchNo() + " of " + b.itemName() + " at " + b.branchName())
                    .before(values(b.status(), b.blockReason())).after(values(to.name(), why)));
        }
        return detail(tenantId, batch(tenantId, id));
    }

    /**
     * Gives this batch a batch category, or takes it off (categoryId null) (IJX-03). Only this batch row changes (other
     * branches' rows of the same batch keep their own category). A new category must exist in this business and be
     * active; keeping a category that was made inactive later is fine. Choosing what it already has changes nothing and
     * writes no audit entry.
     */
    @Transactional
    public BatchDetailResponse changeCategory(UUID id, UUID categoryId, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        StockBatch batch = batches.findForUpdate(tenantId, id).orElseThrow(BatchService::notFound);
        requireVersion(batch, version);
        Batch current = batch(tenantId, id);
        if (Objects.equals(current.categoryId(), categoryId)) {
            return detail(tenantId, current);
        }
        BatchCategory category = categoryId == null ? null : categories.findByTenantIdAndId(tenantId, categoryId).orElseThrow(
                () -> new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BATCH_CATEGORY_NOT_FOUND",
                        "This batch category doesn't exist."));
        if (category != null && !category.isActive()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_BATCH_CATEGORY_INACTIVE",
                    "This batch category is inactive. Make it active first, or choose another.");
        }
        batch.changeCategory(categoryId, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH, id,
                (categoryId == null ? "Removed the category of batch " : "Set the category of batch ") + current.batchNo()
                        + " of " + current.itemName() + " at " + current.branchName())
                .before(categoryValues(current.categoryCode(), current.categoryName()))
                .after(categoryValues(category == null ? null : category.getCode(), category == null ? null : category.getName())));
        return detail(tenantId, batch(tenantId, id));
    }

    private static void requireVersion(StockBatch batch, long version) {
        if (batch == null || batch.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this batch. Reload and try again.");
        }
    }

    private static Map<String, Object> categoryValues(String code, String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("categoryCode", code);
        m.put("categoryName", name);
        return m;
    }

    private Batch batch(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(BatchService::notFound);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BATCH_NOT_FOUND", "This batch doesn't exist.");
    }

    private BatchDetailResponse detail(UUID tenantId, Batch b) {
        LocalDate today = StockRules.today(clock);
        BigDecimal value = StockRules.batchValue(b.qty(), StockRules.unitCost(b.landedCost(), b.purchaseRate()));
        List<SameBatchResponse> elsewhere = store.sameBatch(tenantId, b).stream().filter(o -> !o.id().equals(b.id()))
                .map(mapper::toSame).toList();
        return mapper.toDetail(b, value, StockRules.daysToExpiry(b.expiryDate(), today),
                StockRules.expiryState(b.expiryDate(), today, properties.nearExpiryDays()), elsewhere);
    }

    private static BatchStatus parse(String status) {
        for (BatchStatus s : BatchStatus.values()) {
            if (s.name().equals(status)) {
                return s;
            }
        }
        throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_BATCH_STATUS_INVALID",
                "Choose a status from the list.");
    }

    private static String word(String status) {
        return status.toLowerCase(Locale.ROOT);
    }

    private static String verb(BatchStatus to) {
        return switch (to) {
            case BLOCKED -> "Blocked";
            case RECALLED -> "Recalled";
            case ACTIVE -> "Released";
        };
    }

    private static Map<String, Object> values(String status, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", status);
        m.put("reason", reason);
        return m;
    }
}

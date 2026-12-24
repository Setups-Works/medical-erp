package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchCategoryRules;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryStore;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Batch category master (/masters/batch-categories, IJX-03): the groups a pharmacy makes for its batches ("cold chain",
 * "high value"). Read needs {@code inventory.batchcategory.view}, change needs {@code inventory.batchcategory.manage}.
 * The code is stored upper-case, unique per business and fixed once created; the name is unique ignoring case and
 * spaces; a category is never deleted, only made inactive (and can be made active again). Audited; updates are
 * optimistic (If-Match = version); a create may carry an Idempotency-Key. Giving a batch a category and reporting by
 * category are NOT built: they touch the stock ledger tables and the reports.
 */
@Service
public class BatchCategoryService {

    public static final String VIEW = "inventory.batchcategory.view";
    public static final String MANAGE = "inventory.batchcategory.manage";

    private final BatchCategoryStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    BatchCategoryService(BatchCategoryStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record BatchCategory(UUID id, String code, String name, String description, boolean active,
            Instant updatedAt, long version) {
    }

    /** How many categories match the search, by status (the status filter itself does not change them). */
    public record BatchCategoryCounts(long activeCount, long inactiveCount) {
    }

    /** API_GUIDELINES.md page envelope plus the counts for the two tabs. */
    public record BatchCategoryPage(List<BatchCategory> items, int page, int size, long totalItems, int totalPages,
            BatchCategoryCounts counts) {
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(BatchCategory category, boolean replayed) {
    }

    public record NewBatchCategory(String code, String name, String description) {
    }

    /** The values a PUT sets (the code is not among them). */
    public record BatchCategoryChange(String name, String description, boolean active, long version) {
    }

    @Transactional(readOnly = true)
    public BatchCategoryPage list(String q, Boolean active, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String term = q == null || q.isBlank() ? null : BatchCategoryRules.tidy(q);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        BatchCategoryStore.Page rows = store.page(tenantId, term, active, (int) Math.min(offset, Integer.MAX_VALUE),
                size);
        BatchCategoryStore.Counts counts = store.counts(tenantId, term);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new BatchCategoryPage(rows.rows().stream().map(BatchCategoryService::view).toList(), page, size,
                rows.total(), totalPages, new BatchCategoryCounts(counts.active(), counts.inactive()));
    }

    @Transactional(readOnly = true)
    public BatchCategory get(UUID id) {
        permissions.require(VIEW);
        return view(store.find(TenantContext.requireTenantId(), id, false).orElseThrow(BatchCategoryService::notFound));
    }

    @Transactional
    public Created create(NewBatchCategory c, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Values v = new Values(BatchCategoryRules.code(c.code()), BatchCategoryRules.tidy(c.name()),
                BatchCategoryRules.description(c.description()), true);
        if (idempotencyKey != null) {
            BatchCategoryStore.Row earlier = store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, v);
            }
        }
        if (store.codeTaken(tenantId, v.code())) {
            throw codeTaken();
        }
        if (store.nameTaken(tenantId, BatchCategoryRules.nameKey(v.name()), null)) {
            throw nameTaken();
        }
        UUID id;
        try {
            id = store.insert(tenantId, v, idempotencyKey, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            // Another save took the key, the code or the name between the check and the insert.
            BatchCategoryStore.Row earlier = idempotencyKey == null ? null
                    : store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, v);
            }
            throw store.codeTaken(tenantId, v.code()) ? codeTaken() : nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BATCH_CATEGORY, id,
                "Added batch category " + v.code()).after(auditValues(v)));
        return new Created(view(store.find(tenantId, id, false).orElseThrow(BatchCategoryService::notFound)), false);
    }

    @Transactional
    public BatchCategory update(UUID id, BatchCategoryChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        BatchCategoryStore.Row current = store.find(tenantId, id, true).orElseThrow(BatchCategoryService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values cur = current.values();
        Values next = new Values(cur.code(), BatchCategoryRules.tidy(c.name()),
                BatchCategoryRules.description(c.description()), c.active());
        Map<String, Object> before = auditValues(cur);
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        if (store.nameTaken(tenantId, BatchCategoryRules.nameKey(next.name()), id)) {
            throw nameTaken();
        }
        try {
            store.update(tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH_CATEGORY, id, summary(cur, next))
                .before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(BatchCategoryService::notFound));
    }

    private static String summary(Values cur, Values next) {
        if (cur.active() != next.active() && cur.name().equals(next.name())
                && Objects.equals(cur.description(), next.description())) {
            return (next.active() ? "Made batch category " : "Deactivated batch category ") + cur.code()
                    + (next.active() ? " active again" : "");
        }
        return "Changed batch category " + cur.code();
    }

    /** The same key with a different category is a client bug, not a retry. */
    private static Created replay(BatchCategoryStore.Row earlier, Values asked) {
        Values v = earlier.values();
        boolean same = v.code().equals(asked.code())
                && BatchCategoryRules.nameKey(v.name()).equals(BatchCategoryRules.nameKey(asked.name()));
        if (!same) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request key was already used for a different batch category.");
        }
        return new Created(view(earlier), true);
    }

    private static Map<String, Object> auditValues(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", v.code());
        m.put("name", v.name());
        m.put("description", v.description());
        m.put("active", v.active());
        return m;
    }

    private static BatchCategory view(BatchCategoryStore.Row r) {
        Values v = r.values();
        return new BatchCategory(r.id(), v.code(), v.name(), v.description(), v.active(), r.updatedAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BATCH_CATEGORY_NOT_FOUND",
                "This batch category doesn't exist.");
    }

    private static MarunthagamException codeTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_BATCH_CATEGORY_CODE_TAKEN",
                "A batch category with this code already exists.").setProperty("field", "code");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_BATCH_CATEGORY_NAME_TAKEN",
                "A batch category with this name already exists.").setProperty("field", "name");
    }
}

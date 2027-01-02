package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchCategory;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchCategoryRules;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchCategoryCreateRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchCategoryUpdateRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchCategoryPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchCategoryResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.BatchCategoryMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchCategoryRepository;
import com.setupsworks.marunthagam.security.TenantContext;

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

    private final BatchCategoryRepository categories;
    private final BatchCategoryQueries store;
    private final AuditRecorder audit;
    private final Clock clock;
    private final BatchCategoryMapper mapper;

    BatchCategoryService(BatchCategoryRepository categories, BatchCategoryQueries store, AuditRecorder audit, Clock clock, BatchCategoryMapper mapper) {
        this.mapper = mapper;
        this.categories = categories;
        this.store = store;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(BatchCategoryResponse category, boolean replayed) {
    }

    @Transactional(readOnly = true)
    public BatchCategoryPageResponse list(String q, Boolean active, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String term = q == null || q.isBlank() ? null : BatchCategoryRules.tidy(q);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        BatchCategoryQueries.Page rows = store.page(tenantId, term, active, (int) Math.min(offset, Integer.MAX_VALUE),
                size);
        BatchCategoryQueries.Counts counts = store.counts(tenantId, term);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new BatchCategoryPageResponse(rows.rows().stream().map(mapper::toResponse).toList(), page, size,
                rows.total(), totalPages, mapper.toCounts(counts));
    }

    @Transactional(readOnly = true)
    public BatchCategoryResponse get(UUID id) {
        return mapper.toResponse(categories.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(BatchCategoryService::notFound));
    }

    @Transactional
    public Created create(BatchCategoryCreateRequest c, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        String code = BatchCategoryRules.code(c.code());
        String name = BatchCategoryRules.tidy(c.name());
        lock(tenantId);
        if (idempotencyKey != null) {
            BatchCategory earlier = categories.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, code, name);
            }
        }
        if (categories.existsByTenantIdAndCode(tenantId, code)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_BATCH_CATEGORY_CODE_TAKEN",
                    "A batch category with this code already exists.").setProperty("field", "code");
        }
        requireFreeName(tenantId, name, null);
        BatchCategory saved = categories.saveAndFlush(new BatchCategory(tenantId, code, name,
                BatchCategoryRules.description(c.description()), idempotencyKey, TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BATCH_CATEGORY, saved.getId(),
                "Added batch category " + code).after(auditValues(saved)));
        return new Created(mapper.toResponse(saved), false);
    }

    @Transactional
    public BatchCategoryResponse update(UUID id, BatchCategoryUpdateRequest c, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        lock(tenantId);
        BatchCategory category = categories.findForUpdate(tenantId, id).orElseThrow(BatchCategoryService::notFound);
        if (category.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String name = BatchCategoryRules.tidy(c.name());
        String description = BatchCategoryRules.description(c.description());
        boolean sameWords = category.getName().equals(name) && Objects.equals(category.getDescription(), description);
        if (sameWords && category.isActive() == c.active()) {
            return mapper.toResponse(category); // nothing changed: no new version, no audit entry
        }
        requireFreeName(tenantId, name, id);
        Map<String, Object> before = auditValues(category);
        category.change(name, description, c.active(), TenantContext.userId().orElse(null), clock.instant());
        categories.saveAndFlush(category);
        Map<String, Object> after = auditValues(category);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH_CATEGORY, id, summary(category, sameWords))
                .before(before).after(after));
        return mapper.toResponse(category);
    }

    private static String summary(BatchCategory now, boolean onlyStatus) {
        if (onlyStatus) {
            return (now.isActive() ? "Made batch category " : "Deactivated batch category ") + now.getCode()
                    + (now.isActive() ? " active again" : "");
        }
        return "Changed batch category " + now.getCode();
    }

    /** The same key with a different category is a client bug, not a retry. */
    private Created replay(BatchCategory earlier, String code, String name) {
        boolean same = earlier.getCode().equals(code)
                && BatchCategoryRules.nameKey(earlier.getName()).equals(BatchCategoryRules.nameKey(name));
        if (!same) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request key was already used for a different batch category.");
        }
        return new Created(mapper.toResponse(earlier), true);
    }

    /** Two people saving at the same moment wait for each other, so the free code or name is still free when it is saved. */
    private void lock(UUID tenantId) {
        categories.lockKey("batch-category:" + tenantId);
    }

    private void requireFreeName(UUID tenantId, String name, UUID exceptId) {
        if (store.nameTaken(tenantId, BatchCategoryRules.nameKey(name), exceptId)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_BATCH_CATEGORY_NAME_TAKEN",
                    "A batch category with this name already exists.").setProperty("field", "name");
        }
    }

    private static Map<String, Object> auditValues(BatchCategory c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", c.getCode());
        m.put("name", c.getName());
        m.put("description", c.getDescription());
        m.put("active", c.isActive());
        return m;
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BATCH_CATEGORY_NOT_FOUND",
                "This batch category doesn't exist.");
    }
}

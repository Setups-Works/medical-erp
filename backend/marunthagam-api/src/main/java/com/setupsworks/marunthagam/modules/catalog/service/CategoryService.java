package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.CategoryStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Medicine categories and therapeutic classes (/masters/categories, CAT-06): two kinds, each a two-level tree. Needs
 * {@code catalog.item.manage} (the page's roles). Never deleted, only made inactive (catalog rule 3); an inactive
 * group stays on old records. Every change is audited (rule 10); updates are optimistic (If-Match = version).
 */
@Service
public class CategoryService {

    public static final String KIND_CATEGORY = "CATEGORY";
    public static final String KIND_THERAPEUTIC_CLASS = "THERAPEUTIC_CLASS";

    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final CategoryStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CategoryService(CategoryStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code parentId} / {@code parentName} are null for a top-level group. {@code version} is also the ETag. */
    public record Category(UUID id, String kind, UUID parentId, String parentName, String name, boolean active,
            String maxDiscountPct, Instant updatedAt, long version) {
    }

    public record NewCategory(String kind, UUID parentId, String name, String maxDiscountPct) {
    }

    public record CategoryChange(String name, boolean active, String maxDiscountPct, long version) {
    }

    @Transactional(readOnly = true)
    public List<Category> list(String kind, Boolean active) {
        permissions.require(ItemEditService.MANAGE);
        if (kind != null && !kind.equals(KIND_CATEGORY) && !kind.equals(KIND_THERAPEUTIC_CLASS)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_CATEGORY_KIND_UNKNOWN",
                    "Choose category or therapeutic class.");
        }
        return store.list(TenantContext.requireTenantId(), kind, active).stream().map(CategoryService::view).toList();
    }

    @Transactional
    public Category create(NewCategory c) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (!KIND_CATEGORY.equals(c.kind()) && !KIND_THERAPEUTIC_CLASS.equals(c.kind())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_CATEGORY_KIND_UNKNOWN",
                    "Choose category or therapeutic class.");
        }
        BigDecimal maxDiscountPct = maxDiscountPct(c.kind(), c.maxDiscountPct());
        if (c.parentId() != null) {
            // 404 for another tenant's group too: the lookup is tenant-scoped.
            CategoryStore.Row parent = store.find(tenantId, c.parentId(), false).orElseThrow(CategoryService::notFound);
            if (!parent.kind().equals(c.kind()) || parent.parentId() != null || !parent.active()) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_CATEGORY_PARENT_INVALID",
                        "Pick an active top-level group of the same kind as the parent.");
            }
        }
        if (store.nameTaken(tenantId, c.kind(), c.parentId(), c.name(), null)) {
            throw nameTaken();
        }
        UUID id;
        try {
            id = store.insert(tenantId, c.kind(), c.parentId(), c.name(), maxDiscountPct, userId, clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken(); // another save took the name between the check and the insert
        }
        Map<String, Object> after = new java.util.LinkedHashMap<>();
        after.put("name", c.name());
        after.put("kind", c.kind());
        after.put("maxDiscountPct", text(maxDiscountPct));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM_CATEGORY, id, "Added " + label(c.kind())
                + " " + c.name()).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(CategoryService::notFound));
    }

    @Transactional
    public Category update(UUID id, CategoryChange c) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        CategoryStore.Row current = store.find(tenantId, id, true).orElseThrow(CategoryService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        BigDecimal maxDiscountPct = maxDiscountPct(current.kind(), c.maxDiscountPct());
        boolean renamed = !current.name().equals(c.name());
        boolean toggled = current.active() != c.active();
        boolean discountChanged = !same(current.maxDiscountPct(), maxDiscountPct);
        if (!renamed && !toggled && !discountChanged) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        if (renamed && store.nameTaken(tenantId, current.kind(), current.parentId(), c.name(), id)) {
            throw nameTaken();
        }
        if (toggled && !c.active() && current.parentId() == null && store.hasActiveChildren(tenantId, id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_CATEGORY_HAS_ACTIVE_CHILDREN",
                    "Make its sub-groups inactive first.");
        }
        if (toggled && c.active() && current.parentId() != null
                && !store.find(tenantId, current.parentId(), false).orElseThrow(CategoryService::notFound).active()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_CATEGORY_PARENT_INACTIVE",
                    "Make its parent group active first.");
        }
        try {
            store.update(tenantId, id, c.name(), c.active(), maxDiscountPct, userId, clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        Map<String, Object> before = new java.util.LinkedHashMap<>();
        Map<String, Object> after = new java.util.LinkedHashMap<>();
        if (renamed) {
            before.put("name", current.name());
            after.put("name", c.name());
        }
        if (toggled) {
            before.put("active", current.active());
            after.put("active", c.active());
        }
        if (discountChanged) {
            before.put("maxDiscountPct", text(current.maxDiscountPct()));
            after.put("maxDiscountPct", text(maxDiscountPct));
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM_CATEGORY, id,
                "Changed " + label(current.kind()) + " " + c.name()).before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(CategoryService::notFound));
    }

    private static String label(String kind) {
        return KIND_CATEGORY.equals(kind) ? "category" : "therapeutic class";
    }

    private static Category view(CategoryStore.Row r) {
        return new Category(r.id(), r.kind(), r.parentId(), r.parentName(), r.name(), r.active(),
                text(r.maxDiscountPct()), r.updatedAt(), r.version());
    }

    private static BigDecimal maxDiscountPct(String kind, String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (!KIND_CATEGORY.equals(kind)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_CATEGORY_DISCOUNT_NOT_ALLOWED",
                    "Discount caps can only be set on medicine categories.");
        }
        if (!PERCENT.matcher(value).matches() || new BigDecimal(value).compareTo(HUNDRED) > 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_CATEGORY_DISCOUNT_INVALID",
                    "Enter a maximum discount from 0 to 100, with up to 2 decimals.")
                    .setProperty("field", "maxDiscountPct");
        }
        return new BigDecimal(value).setScale(2, RoundingMode.HALF_UP);
    }

    private static String text(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static boolean same(BigDecimal left, BigDecimal right) {
        return left == null ? right == null : right != null && left.compareTo(right) == 0;
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_CATEGORY_NOT_FOUND", "This group doesn't exist.");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_CATEGORY_NAME_TAKEN",
                "This name is already used here.");
    }
}

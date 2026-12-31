package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Category;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateCategoryRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateCategoryRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.CategoryResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.CategoryMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.CategoryRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Medicine categories and therapeutic classes (/masters/categories, CAT-06): two kinds, each a two-level tree. The
 * controller checks the permission. Never deleted, only made inactive (catalog rule 3); an inactive group stays on old
 * records. Every change is audited (rule 10); updates are optimistic (If-Match = version).
 */
@Service
public class CategoryService {

    public static final String KIND_CATEGORY = "CATEGORY";
    public static final String KIND_THERAPEUTIC_CLASS = "THERAPEUTIC_CLASS";

    private static final String NAME_INDEX = "ux_item_category_name";
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final CategoryRepository categories;
    private final CategoryMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    CategoryService(CategoryRepository categories, CategoryMapper mapper, AuditRecorder audit, Clock clock) {
        this.categories = categories;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    /** Null = both kinds / any status. Not paged: a pharmacy's tree is small. */
    @Transactional(readOnly = true)
    public List<CategoryResponse> list(String kind, Boolean active) {
        if (kind != null) {
            checkKind(kind);
        }
        return categories.findTree(TenantContext.requireTenantId()).stream()
                .filter(c -> (kind == null || c.getKind().equals(kind)) && (active == null || c.isActive() == active))
                .map(mapper::toResponse).toList();
    }

    @Transactional
    public CategoryResponse create(CreateCategoryRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        checkKind(request.kind());
        String name = request.name().trim();
        BigDecimal maxDiscountPct = maxDiscountPct(request.kind(), request.maxDiscountPct());
        Category parent = null;
        if (request.parentId() != null) {
            // 404 for another tenant's group too: the lookup is tenant-scoped.
            parent = categories.findByTenantIdAndId(tenantId, request.parentId()).orElseThrow(CategoryService::notFound);
            if (!parent.getKind().equals(request.kind()) || parent.getParent() != null || !parent.isActive()) {
                throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_CATEGORY_PARENT_INVALID",
                        "Pick an active top-level group of the same kind as the parent.");
            }
        }
        checkNameFree(tenantId, request.kind(), parent, name, UUID.randomUUID());
        Category added = save(new Category(tenantId, request.kind(), parent, name, maxDiscountPct, userId(),
                clock.instant()));
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("name", name);
        after.put("kind", added.getKind());
        after.put("maxDiscountPct", text(added.getMaxDiscountPct()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM_CATEGORY, added.getId(),
                "Added " + label(added.getKind()) + " " + name).after(after));
        return mapper.toResponse(added);
    }

    @Transactional
    public CategoryResponse update(UUID id, UpdateCategoryRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Category group = categories.findForUpdate(tenantId, id).orElseThrow(CategoryService::notFound);
        if (group.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String name = request.name().trim();
        boolean active = request.active();
        BigDecimal maxDiscountPct = maxDiscountPct(group.getKind(), request.maxDiscountPct());
        Map<String, Object> before = auditValues(group.getName(), group.isActive(), group.getMaxDiscountPct());
        Map<String, Object> after = auditValues(name, active, maxDiscountPct);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return mapper.toResponse(group); // nothing changed: no new version, no audit entry
        }
        if (before.containsKey("name")) {
            checkNameFree(tenantId, group.getKind(), group.getParent(), name, id);
        }
        if (before.containsKey("active")) {
            checkStatusChange(tenantId, group, active);
        }
        group.change(name, active, maxDiscountPct, userId(), clock.instant());
        save(group);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM_CATEGORY, id,
                "Changed " + label(group.getKind()) + " " + name).before(before).after(after));
        return mapper.toResponse(group);
    }

    /** The group a medicine names, at either level, inside that medicine's transaction; a new top-level one if none. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Category findOrAdd(String kind, String rawName) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = SearchText.tidy(rawName);
        List<Category> existing = categories.findByName(tenantId, kind, name);
        if (!existing.isEmpty()) {
            Category group = existing.getFirst();
            if (!group.isActive()) {
                throw new MarunthagamException(ErrorKind.INVALID,
                        KIND_THERAPEUTIC_CLASS.equals(kind) ? "CATALOG_CLASS_INACTIVE" : "CATALOG_CATEGORY_INACTIVE",
                        group.getName() + " is in your list but inactive. Make it active first, or choose another.");
            }
            return group;
        }
        Category added = save(new Category(tenantId, kind, null, name, null, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM_CATEGORY, added.getId(),
                "Added " + label(kind) + " " + name).after(Map.of("name", name, "kind", kind)));
        return added;
    }

    private void checkStatusChange(UUID tenantId, Category group, boolean active) {
        if (!active && group.getParent() == null && categories.hasActiveChildren(tenantId, group.getId())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_CATEGORY_HAS_ACTIVE_CHILDREN",
                    "Make its sub-groups inactive first.");
        }
        if (active && group.getParent() != null && !group.getParent().isActive()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_CATEGORY_PARENT_INACTIVE",
                    "Make its parent group active first.");
        }
    }

    private void checkNameFree(UUID tenantId, String kind, Category parent, String name, UUID exceptId) {
        boolean taken = parent == null ? categories.topNameTaken(tenantId, kind, name, exceptId)
                : categories.nameTakenUnder(tenantId, parent.getId(), name, exceptId);
        if (taken) {
            throw nameTaken();
        }
    }

    /** Writes at once, so a name another save took since the check is answered here. */
    private Category save(Category group) {
        try {
            return categories.saveAndFlush(group);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(NAME_INDEX)) {
                throw nameTaken();
            }
            throw e;
        }
    }

    private static void checkKind(String kind) {
        if (!KIND_CATEGORY.equals(kind) && !KIND_THERAPEUTIC_CLASS.equals(kind)) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_CATEGORY_KIND_UNKNOWN",
                    "Choose category or therapeutic class.");
        }
    }

    private static BigDecimal maxDiscountPct(String kind, String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (!KIND_CATEGORY.equals(kind)) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_CATEGORY_DISCOUNT_NOT_ALLOWED",
                    "Discount caps can only be set on medicine categories.");
        }
        if (!PERCENT.matcher(value).matches() || new BigDecimal(value).compareTo(HUNDRED) > 0) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_CATEGORY_DISCOUNT_INVALID",
                    "Enter a maximum discount from 0 to 100, with up to 2 decimals.")
                    .setProperty("field", "maxDiscountPct");
        }
        return new BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY);
    }

    private static Map<String, Object> auditValues(String name, boolean active, BigDecimal maxDiscountPct) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("active", active);
        m.put("maxDiscountPct", text(maxDiscountPct));
        return m;
    }

    private static String text(BigDecimal percent) {
        return percent == null ? null : percent.toPlainString();
    }

    private static String label(String kind) {
        return KIND_CATEGORY.equals(kind) ? "category" : "therapeutic class";
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_CATEGORY_NOT_FOUND", "This group doesn't exist.");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_CATEGORY_NAME_TAKEN",
                "This name is already used here.");
    }
}

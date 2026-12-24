package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.BundleRules;
import com.setupsworks.marunthagam.modules.catalog.repository.BundleStore;
import com.setupsworks.marunthagam.modules.catalog.repository.BundleStore.Component;
import com.setupsworks.marunthagam.modules.catalog.repository.BundleStore.ItemState;
import com.setupsworks.marunthagam.modules.catalog.repository.BundleStore.Row;
import com.setupsworks.marunthagam.modules.catalog.repository.BundleStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bundles / kits (/masters/items/bundles, CAT-26): one sellable line made of component medicines. Read needs
 * {@code catalog.bundle.view}, change needs {@code catalog.bundle.manage}. A bundle is never deleted, only made inactive
 * (history), and a component is never a bundle (bundles are not items, so no nesting and no self-reference). Audited;
 * updates are optimistic (If-Match = version); create takes an Idempotency-Key.
 *
 * <p>This is the master only. Billing does not read bundles and nothing takes stock from the components yet: that happens
 * when a bundle is sold, in the sale posting that does not exist. No price is stored either.
 */
@Service
public class BundleService {

    public static final String VIEW = "catalog.bundle.view";
    public static final String MANAGE = "catalog.bundle.manage";

    private final BundleStore store;
    private final BundleProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    BundleService(BundleStore store, BundleProperties properties, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** A component with its medicine's state now; {@code qty} is decimal text ("2", "0.5"). */
    public record BundleComponent(UUID itemId, String itemName, String itemCode, boolean itemActive,
            boolean itemDiscontinued, String qty) {
    }

    public record Bundle(UUID id, String code, String name, String barcode, boolean active,
            List<BundleComponent> components, Instant updatedAt, long version) {
    }

    public record BundleCounts(long active, long inactive) {
    }

    /** API_GUIDELINES.md page envelope plus the tab counts (for the search, whatever the active filter). */
    public record BundlePage(List<Bundle> items, int page, int size, long totalItems, int totalPages, BundleCounts counts) {
    }

    public record BundleOptions(int minComponents, int maxComponents, int nameMax, int codeMax) {
    }

    /** What the client sends for one component: the medicine and decimal text for how many go in one bundle. */
    public record NewComponent(UUID itemId, String qty) {
    }

    /** The whole set of values (create and PUT), as the client sent them; the service tidies the text. */
    public record BundleChange(String code, String name, String barcode, boolean active, List<NewComponent> components,
            long version) {
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(Bundle bundle, boolean replayed) {
    }

    public record BundleUse(UUID id, String name, String code) {
    }

    /** The active bundles a medicine is a component of (the warning before it is deactivated or discontinued). */
    public record ItemBundles(UUID itemId, List<BundleUse> items) {
    }

    public BundleOptions options() {
        permissions.require(VIEW);
        return new BundleOptions(properties.minComponents(), properties.maxComponents(), BundleRules.NAME_MAX,
                BundleRules.CODE_MAX);
    }

    @Transactional(readOnly = true)
    public BundlePage list(String q, Boolean active, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String term = BundleRules.tidy(q);
        long offset = (long) page * size;
        BundleStore.Page rows = store.page(tenantId, term, active, (int) Math.min(offset, Integer.MAX_VALUE), size);
        BundleStore.Counts c = store.counts(tenantId, term);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new BundlePage(rows.rows().stream().map(BundleService::view).toList(), page, size, rows.total(),
                totalPages, new BundleCounts(c.active(), c.inactive()));
    }

    @Transactional(readOnly = true)
    public Bundle get(UUID id) {
        permissions.require(VIEW);
        return view(store.find(TenantContext.requireTenantId(), id, false).orElseThrow(BundleService::notFound));
    }

    @Transactional(readOnly = true)
    public ItemBundles usingItem(UUID itemId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (store.itemStates(tenantId, List.of(itemId)).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
        return new ItemBundles(itemId, store.activeUsing(tenantId, itemId).stream()
                .map(u -> new BundleUse(u.bundleId(), u.name(), u.code())).toList());
    }

    @Transactional
    public Created create(BundleChange c, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Values v = values(c);
        List<Component> components = components(c.components());
        if (idempotencyKey != null) {
            Row earlier = store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, v, components);
            }
        }
        checkUsable(tenantId, components, Set.of());
        checkUnique(tenantId, v, null);
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        UUID id;
        try {
            id = store.insert(tenantId, v, idempotencyKey, userId, now);
        } catch (DuplicateKeyException e) {
            throw duplicate(e); // another save took the name, code, barcode or key between the check and the insert
        }
        store.replaceLines(tenantId, id, components, userId, now);
        Row saved = store.find(tenantId, id, false).orElseThrow(BundleService::notFound);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM_BUNDLE, id, "Added bundle " + v.name())
                .after(auditValues(saved)));
        return new Created(view(saved), false);
    }

    @Transactional
    public Bundle update(UUID id, BundleChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row current = store.find(tenantId, id, true).orElseThrow(BundleService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values next = values(c);
        List<Component> components = components(c.components());
        List<Component> saved = current.lines().stream().map(l -> new Component(l.itemId(), l.qty())).toList();
        boolean linesChanged = !sameLines(saved, components);
        Map<String, Object> before = auditValues(current);
        Map<String, Object> after = auditValues(next, components, current);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        // Only what is new is checked, so a bundle can still be saved (or made inactive) after one of its old components
        // was deactivated; making it active again checks every component.
        boolean reactivating = !current.values().active() && next.active();
        Set<UUID> kept = new HashSet<>();
        if (!reactivating) {
            saved.forEach(s -> kept.add(s.itemId()));
        }
        if (next.active()) {
            checkUsable(tenantId, components, kept);
        } else {
            checkKnown(tenantId, components);
        }
        checkUnique(tenantId, next, current);
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        try {
            store.update(tenantId, id, next, userId, now);
        } catch (DuplicateKeyException e) {
            throw duplicate(e);
        }
        if (linesChanged) {
            store.replaceLines(tenantId, id, components, userId, now);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM_BUNDLE, id, "Changed bundle " + next.name())
                .before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(BundleService::notFound));
    }

    // ---------------------------------------------------------------- rules

    /** Header text tidied: name trimmed with spaces collapsed, an empty code or barcode stored as none. */
    private static Values values(BundleChange c) {
        String name = BundleRules.tidy(c.name());
        if (name == null || name.length() > BundleRules.NAME_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "Enter a name of up to " + BundleRules.NAME_MAX + " characters.").setProperty("field", "name");
        }
        return new Values(trimmedOrNull(c.code()), name, trimmedOrNull(c.barcode()), c.active());
    }

    private static String trimmedOrNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Parses the quantities and checks the count and that no medicine is listed twice. */
    private List<Component> components(List<NewComponent> in) {
        List<Component> out = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < in.size(); i++) {
            NewComponent n = in.get(i);
            BigDecimal qty = BundleRules.qty(n.qty(), "components[" + i + "].qty");
            if (!seen.add(n.itemId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_BUNDLE_COMPONENT_DUPLICATE",
                        "A medicine can be in a bundle only once. Change its quantity instead.")
                        .setProperty("field", "components[" + i + "].itemId");
            }
            out.add(new Component(n.itemId(), qty));
        }
        if (out.size() < properties.minComponents()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_BUNDLE_COMPONENTS_COUNT",
                    "A bundle needs at least " + properties.minComponents() + " different medicines.")
                    .setProperty("field", "components");
        }
        if (out.size() > properties.maxComponents()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_BUNDLE_COMPONENTS_COUNT",
                    "A bundle can have at most " + properties.maxComponents() + " medicines.")
                    .setProperty("field", "components");
        }
        return out;
    }

    /** Every component must exist in this business; {@code skip} are old components kept as they are. */
    private void checkUsable(UUID tenantId, List<Component> components, Set<UUID> skip) {
        Map<UUID, ItemState> states = states(tenantId, components);
        for (int i = 0; i < components.size(); i++) {
            ItemState s = states.get(components.get(i).itemId());
            if (s != null && skip.contains(s.id())) {
                continue;
            }
            String field = "components[" + i + "].itemId";
            if (s == null) {
                throw invalid("This medicine doesn't exist.", field);
            }
            if (!s.active()) {
                throw invalid(s.name() + " is inactive, so it can't be part of a bundle.", field);
            }
            if (s.discontinued()) {
                throw invalid(s.name() + " is discontinued, so it can't be part of a bundle.", field);
            }
        }
    }

    /** Making a bundle inactive keeps its history even when a component has since gone: it only has to exist. */
    private void checkKnown(UUID tenantId, List<Component> components) {
        Map<UUID, ItemState> states = states(tenantId, components);
        for (int i = 0; i < components.size(); i++) {
            if (!states.containsKey(components.get(i).itemId())) {
                throw invalid("This medicine doesn't exist.", "components[" + i + "].itemId");
            }
        }
    }

    private Map<UUID, ItemState> states(UUID tenantId, List<Component> components) {
        return store.itemStates(tenantId, components.stream().map(Component::itemId).toList());
    }

    private static MarunthagamException invalid(String message, String field) {
        // The same answer for unknown, another business's, inactive and discontinued medicines.
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_BUNDLE_COMPONENT_INVALID", message)
                .setProperty("field", field);
    }

    /** Name, code and barcode are each free, checked only where they differ from the saved bundle. */
    private void checkUnique(UUID tenantId, Values v, Row current) {
        UUID id = current == null ? null : current.id();
        Values old = current == null ? null : current.values();
        if ((old == null || !v.name().equalsIgnoreCase(old.name())) && store.nameTaken(tenantId, v.name(), id)) {
            throw taken("CATALOG_BUNDLE_NAME_TAKEN", "Another bundle already has this name.", "name");
        }
        if (v.code() != null && (old == null || !v.code().equalsIgnoreCase(old.code()))
                && store.codeTaken(tenantId, v.code(), id)) {
            throw taken("CATALOG_BUNDLE_CODE_TAKEN", "A bundle or medicine already uses this code.", "code");
        }
        if (v.barcode() != null && (old == null || !v.barcode().equalsIgnoreCase(old.barcode()))
                && store.barcodeTaken(tenantId, v.barcode(), id)) {
            throw taken("CATALOG_BUNDLE_BARCODE_TAKEN", "A bundle or medicine already uses this barcode.", "barcode");
        }
    }

    /** The unique index that lost a race, by name (the failed statement leaves no room for another query). */
    private static MarunthagamException duplicate(DuplicateKeyException e) {
        String m = String.valueOf(e.getMessage());
        if (m.contains("ux_item_bundle_code")) {
            return taken("CATALOG_BUNDLE_CODE_TAKEN", "A bundle or medicine already uses this code.", "code");
        }
        if (m.contains("ux_item_bundle_barcode")) {
            return taken("CATALOG_BUNDLE_BARCODE_TAKEN", "A bundle or medicine already uses this barcode.", "barcode");
        }
        if (m.contains("ux_item_bundle_idempotency")) {
            return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_REQUEST_IN_PROGRESS",
                    "This bundle is already being saved. Wait a moment and check the list.");
        }
        return taken("CATALOG_BUNDLE_NAME_TAKEN", "Another bundle already has this name.", "name");
    }

    private static MarunthagamException taken(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.CONFLICT, code, message).setProperty("field", field);
    }

    /** The same key with a different bundle is a client bug, not a retry. */
    private Created replay(Row earlier, Values v, List<Component> components) {
        boolean same = earlier.values().name().equalsIgnoreCase(v.name())
                && sameLines(earlier.lines().stream().map(l -> new Component(l.itemId(), l.qty())).toList(), components);
        if (!same) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request key was already used for a different bundle.");
        }
        return new Created(view(earlier), true);
    }

    private static boolean sameLines(List<Component> a, List<Component> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).itemId().equals(b.get(i).itemId()) || a.get(i).qty().compareTo(b.get(i).qty()) != 0) {
                return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- views and audit

    private static Bundle view(Row r) {
        Values v = r.values();
        return new Bundle(r.id(), v.code(), v.name(), v.barcode(), v.active(),
                r.lines().stream().map(l -> new BundleComponent(l.itemId(), l.itemName(), l.itemCode(), l.itemActive(),
                        l.itemDiscontinued(), BundleRules.qtyText(l.qty()))).toList(),
                r.updatedAt(), r.version());
    }

    private static Map<String, Object> auditValues(Row r) {
        Map<String, Object> m = header(r.values());
        m.put("components", r.lines().stream().map(l -> l.itemName() + " x " + BundleRules.qtyText(l.qty())).toList());
        return m;
    }

    /** The new values; component names come from the saved row, or from the medicines when they are new. */
    private Map<String, Object> auditValues(Values v, List<Component> components, Row current) {
        Map<UUID, String> names = new LinkedHashMap<>();
        current.lines().forEach(l -> names.put(l.itemId(), l.itemName()));
        List<UUID> unknown = components.stream().map(Component::itemId).filter(i -> !names.containsKey(i)).toList();
        store.itemStates(TenantContext.requireTenantId(), unknown).forEach((id, s) -> names.put(id, s.name()));
        Map<String, Object> m = header(v);
        m.put("components", components.stream()
                .map(c -> names.getOrDefault(c.itemId(), c.itemId().toString()) + " x " + BundleRules.qtyText(c.qty()))
                .toList());
        return m;
    }

    private static Map<String, Object> header(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", v.code());
        m.put("name", v.name());
        m.put("barcode", v.barcode());
        m.put("active", v.active());
        return m;
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_BUNDLE_NOT_FOUND", "This bundle doesn't exist.");
    }
}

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
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Bundle;
import com.setupsworks.marunthagam.modules.catalog.domain.BundleLine;
import com.setupsworks.marunthagam.modules.catalog.domain.BundleRules;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.dto.request.BundleComponentRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateBundleRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateBundleRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BundleOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BundlePageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BundleResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemBundlesResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.BundleMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.BarcodeRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.BundleRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.BundleSpecifications;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bundles / kits (/masters/items/bundles, CAT-26): one sellable line made of component medicines. The controller checks
 * the permission. A bundle is never deleted, only made inactive (history), and a component is never a bundle (bundles are
 * not items, so no nesting and no self-reference). Audited; updates are optimistic (If-Match = version); create takes an
 * Idempotency-Key. This is the master only: it stores no price and moves no stock.
 */
@Service
public class BundleService {

    private final BundleRepository bundles;
    private final ItemRepository items;
    private final BarcodeRepository barcodes;
    private final BundleProperties properties;
    private final BundleMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    BundleService(BundleRepository bundles, ItemRepository items, BarcodeRepository barcodes,
            BundleProperties properties, BundleMapper mapper, AuditRecorder audit, Clock clock) {
        this.bundles = bundles;
        this.items = items;
        this.barcodes = barcodes;
        this.properties = properties;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(BundleResponse bundle, boolean replayed) {
    }

    /** The header text, tidied. */
    private record Header(String code, String name, String barcode, boolean active) {
    }

    /** One line as asked for: the quantity parsed, the medicine not looked up yet. */
    private record Component(UUID itemId, BigDecimal qty) {
    }

    public BundleOptionsResponse options() {
        return new BundleOptionsResponse(properties.minComponents(), properties.maxComponents(), BundleRules.NAME_MAX,
                BundleRules.CODE_MAX);
    }

    @Transactional(readOnly = true)
    public BundlePageResponse list(String q, Boolean active, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String term = BundleRules.tidy(q);
        Page<Bundle> found = bundles.findAll(BundleSpecifications.matching(tenantId, term, active),
                Paging.at(page, size));
        return new BundlePageResponse(found.getContent().stream().map(mapper::toResponse).toList(), page, size,
                found.getTotalElements(), found.getTotalPages(),
                new BundlePageResponse.Counts(bundles.count(BundleSpecifications.matching(tenantId, term, true)),
                        bundles.count(BundleSpecifications.matching(tenantId, term, false))));
    }

    @Transactional(readOnly = true)
    public BundleResponse get(UUID id) {
        return mapper.toResponse(bundles.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(BundleService::notFound));
    }

    @Transactional(readOnly = true)
    public ItemBundlesResponse usingItem(UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (!items.existsByTenantIdAndId(tenantId, itemId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
        return new ItemBundlesResponse(itemId,
                bundles.findActiveWithItem(tenantId, itemId).stream().map(mapper::toUse).toList());
    }

    @Transactional
    public Created create(CreateBundleRequest request, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        Header header = header(request.code(), request.name(), request.barcode(), true);
        List<Component> components = components(request.components());
        if (idempotencyKey != null) {
            Bundle earlier = bundles.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, header, components);
            }
        }
        Map<UUID, Item> medicines = medicines(tenantId, components);
        checkUsable(components, medicines, Set.of());
        checkUnique(tenantId, header, null);
        UUID by = userId();
        Instant now = clock.instant();
        Bundle bundle = save(new Bundle(tenantId, header.code(), header.name(), header.barcode(), idempotencyKey,
                lines(components, medicines, by, now), by, now));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM_BUNDLE, bundle.getId(),
                "Added bundle " + bundle.getName()).after(auditValues(bundle)));
        return new Created(mapper.toResponse(bundle), false);
    }

    @Transactional
    public BundleResponse update(UUID id, UpdateBundleRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Bundle bundle = bundles.findForUpdate(tenantId, id).orElseThrow(BundleService::notFound);
        if (bundle.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Header next = header(request.code(), request.name(), request.barcode(), request.active());
        List<Component> components = components(request.components());
        Map<UUID, Item> medicines = medicines(tenantId, components);
        Map<String, Object> before = auditValues(bundle);
        Map<String, Object> after = auditValues(next, components.stream()
                .map(c -> described(medicines.containsKey(c.itemId()) ? medicines.get(c.itemId()).getName()
                        : c.itemId().toString(), c.qty())).toList());
        boolean linesChanged = !sameLines(bundle.getLines(), components);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty() && !linesChanged) {
            return mapper.toResponse(bundle); // nothing changed: no new version, no audit entry
        }
        checkComponents(bundle, next, components, medicines);
        checkUnique(tenantId, next, bundle);
        UUID by = userId();
        Instant now = clock.instant();
        bundle.change(next.code(), next.name(), next.barcode(), next.active(), by, now);
        if (linesChanged) {
            bundle.replaceLines(lines(components, medicines, by, now));
        }
        save(bundle);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM_BUNDLE, id, "Changed bundle " + next.name())
                .before(before).after(after));
        return mapper.toResponse(bundle);
    }

    // ---------------------------------------------------------------- rules

    /** Name trimmed with spaces collapsed; an empty code or barcode is stored as none. */
    private static Header header(String code, String rawName, String barcode, boolean active) {
        String name = BundleRules.tidy(rawName);
        if (name == null || name.length() > BundleRules.NAME_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED",
                    "Enter a name of up to " + BundleRules.NAME_MAX + " characters.").setProperty("field", "name");
        }
        return new Header(trimmedOrNull(code), name, trimmedOrNull(barcode), active);
    }

    private static String trimmedOrNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Parses the quantities and checks the count and that no medicine is listed twice. */
    private List<Component> components(List<BundleComponentRequest> requested) {
        List<Component> out = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < requested.size(); i++) {
            BundleComponentRequest c = requested.get(i);
            BigDecimal qty = BundleRules.qty(c.qty(), "components[" + i + "].qty");
            if (!seen.add(c.itemId())) {
                throw refused("CATALOG_BUNDLE_COMPONENT_DUPLICATE",
                        "A medicine can be in a bundle only once. Change its quantity instead.", itemField(i));
            }
            out.add(new Component(c.itemId(), qty));
        }
        if (out.size() < properties.minComponents()) {
            throw refused("CATALOG_BUNDLE_COMPONENTS_COUNT",
                    "A bundle needs at least " + properties.minComponents() + " different medicines.", "components");
        }
        if (out.size() > properties.maxComponents()) {
            throw refused("CATALOG_BUNDLE_COMPONENTS_COUNT",
                    "A bundle can have at most " + properties.maxComponents() + " medicines.", "components");
        }
        return out;
    }

    /**
     * Only what is new is checked, so a bundle can still be saved (or made inactive) after one of its old components was
     * deactivated; making it active again checks every component. An inactive bundle's medicines only have to exist.
     */
    private static void checkComponents(Bundle bundle, Header next, List<Component> components,
            Map<UUID, Item> medicines) {
        if (!next.active()) {
            for (int i = 0; i < components.size(); i++) {
                if (!medicines.containsKey(components.get(i).itemId())) {
                    throw invalid("This medicine doesn't exist.", i);
                }
            }
            return;
        }
        boolean reactivating = !bundle.isActive();
        checkUsable(components, medicines, reactivating ? Set.of()
                : bundle.getLines().stream().map(l -> l.getItem().getId()).collect(Collectors.toSet()));
    }

    /** Every component must be a usable medicine of this business; {@code kept} are old ones, left as they are. */
    private static void checkUsable(List<Component> components, Map<UUID, Item> medicines, Set<UUID> kept) {
        for (int i = 0; i < components.size(); i++) {
            Item item = medicines.get(components.get(i).itemId());
            if (item == null) {
                throw invalid("This medicine doesn't exist.", i);
            }
            if (kept.contains(item.getId())) {
                continue;
            }
            if (!item.isActive()) {
                throw invalid(item.getName() + " is inactive, so it can't be part of a bundle.", i);
            }
            if (item.isDiscontinued()) {
                throw invalid(item.getName() + " is discontinued, so it can't be part of a bundle.", i);
            }
        }
    }

    /** Name, code and barcode are each free, checked only where they differ from the saved bundle. */
    private void checkUnique(UUID tenantId, Header next, Bundle current) {
        UUID id = current == null ? UUID.randomUUID() : current.getId();
        if ((current == null || !next.name().equalsIgnoreCase(current.getName()))
                && bundles.nameTaken(tenantId, next.name(), id)) {
            throw nameTaken();
        }
        // A code or barcode must find one thing, so it can't belong to a medicine either.
        if (next.code() != null && (current == null || !next.code().equalsIgnoreCase(current.getCode()))
                && (bundles.codeTaken(tenantId, next.code(), id) || items.codeInUse(tenantId, next.code()))) {
            throw codeTaken();
        }
        if (next.barcode() != null && (current == null || !next.barcode().equalsIgnoreCase(current.getBarcode()))
                && (bundles.barcodeTaken(tenantId, next.barcode(), id)
                        || barcodes.codeInUse(tenantId, next.barcode()))) {
            throw barcodeTaken();
        }
    }

    /** Writes at once, so what another save took since the checks is answered here. */
    private Bundle save(Bundle bundle) {
        try {
            return bundles.saveAndFlush(bundle);
        } catch (DataIntegrityViolationException e) {
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.contains("ux_item_bundle_name")) {
                throw nameTaken();
            }
            if (cause.contains("ux_item_bundle_code")) {
                throw codeTaken();
            }
            if (cause.contains("ux_item_bundle_barcode")) {
                throw barcodeTaken();
            }
            if (cause.contains("ux_item_bundle_idempotency")) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_REQUEST_IN_PROGRESS",
                        "This bundle is already being saved. Wait a moment and check the list.");
            }
            throw e;
        }
    }

    /** The same key with a different bundle is a client bug, not a retry. */
    private Created replay(Bundle earlier, Header header, List<Component> components) {
        if (!earlier.getName().equalsIgnoreCase(header.name()) || !sameLines(earlier.getLines(), components)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request key was already used for a different bundle.");
        }
        return new Created(mapper.toResponse(earlier), true);
    }

    private static boolean sameLines(List<BundleLine> saved, List<Component> asked) {
        if (saved.size() != asked.size()) {
            return false;
        }
        for (int i = 0; i < saved.size(); i++) {
            if (!saved.get(i).getItem().getId().equals(asked.get(i).itemId())
                    || saved.get(i).getQty().compareTo(asked.get(i).qty()) != 0) {
                return false;
            }
        }
        return true;
    }

    private Map<UUID, Item> medicines(UUID tenantId, List<Component> components) {
        return items.findByTenantIdAndIdIn(tenantId, components.stream().map(Component::itemId).toList()).stream()
                .collect(Collectors.toMap(Item::getId, Function.identity()));
    }

    private static List<BundleLine> lines(List<Component> components, Map<UUID, Item> medicines, UUID by, Instant now) {
        List<BundleLine> lines = new ArrayList<>();
        for (Component c : components) {
            lines.add(new BundleLine(medicines.get(c.itemId()), lines.size() + 1, c.qty(), by, now));
        }
        return lines;
    }

    // ---------------------------------------------------------------- audit and errors

    private static Map<String, Object> auditValues(Bundle b) {
        return auditValues(new Header(b.getCode(), b.getName(), b.getBarcode(), b.isActive()),
                b.getLines().stream().map(l -> described(l.getItem().getName(), l.getQty())).toList());
    }

    private static Map<String, Object> auditValues(Header h, List<String> components) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", h.code());
        m.put("name", h.name());
        m.put("barcode", h.barcode());
        m.put("active", h.active());
        m.put("components", components);
        return m;
    }

    private static String described(String medicine, BigDecimal qty) {
        return medicine + " x " + BundleRules.qtyText(qty);
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static String itemField(int index) {
        return "components[" + index + "].itemId";
    }

    private static MarunthagamException invalid(String message, int index) {
        // The same code for unknown, another business's, inactive and discontinued medicines.
        return refused("CATALOG_BUNDLE_COMPONENT_INVALID", message, itemField(index));
    }

    private static MarunthagamException refused(String code, String message, String field) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, code, message).setProperty("field", field);
    }

    private static MarunthagamException nameTaken() {
        return taken("CATALOG_BUNDLE_NAME_TAKEN", "Another bundle already has this name.", "name");
    }

    private static MarunthagamException codeTaken() {
        return taken("CATALOG_BUNDLE_CODE_TAKEN", "A bundle or medicine already uses this code.", "code");
    }

    private static MarunthagamException barcodeTaken() {
        return taken("CATALOG_BUNDLE_BARCODE_TAKEN", "A bundle or medicine already uses this barcode.", "barcode");
    }

    private static MarunthagamException taken(String code, String message, String field) {
        return new MarunthagamException(ErrorKind.CONFLICT, code, message).setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_BUNDLE_NOT_FOUND", "This bundle doesn't exist.");
    }
}

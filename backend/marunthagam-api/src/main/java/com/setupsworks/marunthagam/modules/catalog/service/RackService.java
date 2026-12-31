package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemRack;
import com.setupsworks.marunthagam.modules.catalog.domain.Rack;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateRackRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.RackItemsRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateRackRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemRacksResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.RackItemPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.RackPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.RackPlacedResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.RackResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.RackMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRackRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.RackRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.RackSpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rack management (/inventory/racks, CAT-07): the rack / shelf / bin locations of each branch. The controller checks the
 * permission. The code is stored upper-case and is unique per branch; a rack is never deleted, only made inactive, and
 * never moves to another branch. Audited; updates are optimistic (If-Match = version). A medicine is kept on at most one
 * rack per branch: putting it on another moves it. A rack that still holds medicines can't be made inactive.
 */
@Service
public class RackService {

    private static final String CODE_INDEX = "uq_rack_branch_code";
    private static final String PLACE_KEY = "pk_item_rack";

    private final RackRepository racks;
    private final ItemRackRepository places;
    private final BranchDirectory branches;
    private final RackMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    RackService(RackRepository racks, ItemRackRepository places, BranchDirectory branches, RackMapper mapper,
            AuditRecorder audit, Clock clock) {
        this.racks = racks;
        this.places = places;
        this.branches = branches;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RackPageResponse list(UUID branchId, String q, Boolean active, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> names = branchNames(tenantId);
        if (branchId != null && !names.containsKey(branchId)) {
            throw branchNotFound();
        }
        String term = q == null || q.isBlank() ? null : SearchText.tidy(q);
        List<UUID> byName = names.keySet().stream()
                .sorted(Comparator.comparing((UUID id) -> names.get(id).toLowerCase(Locale.ROOT))
                        .thenComparing(UUID::toString))
                .toList();
        Page<Rack> found = racks.findAll(RackSpecifications.matching(tenantId, branchId, term, active, byName),
                Paging.at(page, size));
        Map<UUID, Long> counts = itemCounts(tenantId, found.getContent().stream().map(Rack::getId).toList());
        return new RackPageResponse(
                found.getContent().stream().map(r -> mapper.toResponse(r, names.get(r.getBranchId()),
                        counts.getOrDefault(r.getId(), 0L))).toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional
    public RackResponse create(CreateRackRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        String branchName = branchNames(tenantId).get(request.branchId());
        if (branchName == null) {
            throw branchNotFound(); // another tenant's branch looks the same as one that doesn't exist
        }
        String code = normaliseCode(request.code());
        String name = SearchText.tidy(request.name());
        String note = note(request.note());
        if (racks.codeTaken(tenantId, request.branchId(), code, UUID.randomUUID())) {
            throw codeTaken();
        }
        Rack rack = save(new Rack(tenantId, request.branchId(), code, name, note, true, userId(), clock.instant()));
        Map<String, Object> after = auditValues(code, name, note, true);
        after.put("branchId", request.branchId());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.RACK, rack.getId(), "Added rack " + code)
                .after(after));
        return mapper.toResponse(rack, branchName, 0);
    }

    @Transactional
    public RackResponse update(UUID id, UpdateRackRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Rack rack = racks.findForUpdate(tenantId, id).orElseThrow(RackService::notFound);
        if (rack.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String code = normaliseCode(request.code());
        String name = SearchText.tidy(request.name());
        String note = note(request.note());
        Map<String, Object> before = auditValues(rack.getCode(), rack.getName(), rack.getNote(), rack.isActive());
        Map<String, Object> after = auditValues(code, name, note, request.active());
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(tenantId, rack); // nothing changed: no new version, no audit entry
        }
        if (racks.codeTaken(tenantId, rack.getBranchId(), code, id)) {
            throw codeTaken();
        }
        long held = itemCount(tenantId, id);
        if (rack.isActive() && !request.active() && held > 0) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_RACK_NOT_EMPTY", "This rack still holds "
                    + held + (held == 1 ? " medicine" : " medicines") + ". Move them to another rack first.");
        }
        rack.change(code, name, note, request.active(), userId(), clock.instant());
        save(rack);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RACK, id, "Changed rack " + code)
                .before(before).after(after));
        return mapper.toResponse(rack, branchNames(tenantId).get(rack.getBranchId()), held);
    }

    /** The medicines kept on a rack, by name. */
    @Transactional(readOnly = true)
    public RackItemPageResponse items(UUID id, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        if (!racks.existsByTenantIdAndId(tenantId, id)) {
            throw notFound();
        }
        Page<Item> found = places.findItems(tenantId, id, Paging.at(page, size));
        return new RackItemPageResponse(found.getContent().stream().map(mapper::toRackItem).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    /** Puts medicines on a rack; one kept elsewhere in the same branch moves here. All or nothing. */
    @Transactional
    public RackPlacedResponse place(UUID id, RackItemsRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        Rack rack = racks.findForUpdate(tenantId, id).orElseThrow(RackService::notFound);
        if (!rack.isActive()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_RACK_INACTIVE",
                    "This rack is inactive. Make it active first.");
        }
        List<UUID> wanted = request.itemIds().stream().distinct().toList();
        if (places.countPlaceable(tenantId, wanted) != wanted.size()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND",
                    "One of these medicines doesn't exist or is inactive. Nothing was changed.").setProperty("field", "itemIds");
        }
        int placed = putOn(tenantId, rack, wanted);
        if (placed > 0) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RACK, id, "Put " + placed
                    + (placed == 1 ? " medicine" : " medicines") + " on rack " + rack.getCode())
                    .after(Map.of("itemIds", wanted)));
        }
        return new RackPlacedResponse(placed, view(tenantId, rack));
    }

    /** Taking off a medicine that isn't there changes nothing. */
    @Transactional
    public void takeOff(UUID id, UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        Rack rack = racks.findForUpdate(tenantId, id).orElseThrow(RackService::notFound);
        if (places.takeOff(tenantId, id, itemId) > 0) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RACK, id,
                    "Took a medicine off rack " + rack.getCode()).before(Map.of("itemId", itemId)));
        }
    }

    /** The rack of one medicine at each branch that has set one, by branch name. */
    @Transactional(readOnly = true)
    public ItemRacksResponse placesOf(UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> names = branchNames(tenantId);
        return new ItemRacksResponse(racks.findByItem(tenantId, itemId).stream()
                .map(r -> mapper.toPlace(r, names.get(r.getBranchId())))
                .sorted(Comparator.comparing((ItemRacksResponse.Place p) -> p.branchName().toLowerCase(Locale.ROOT))
                        .thenComparing(p -> p.branchId().toString()))
                .toList());
    }

    /** How many were not on this rack before. */
    private int putOn(UUID tenantId, Rack rack, List<UUID> itemIds) {
        UUID by = userId();
        Instant now = clock.instant();
        Map<UUID, ItemRack> current = places.findForUpdate(tenantId, rack.getBranchId(), itemIds).stream()
                .collect(Collectors.toMap(ItemRack::getItemId, Function.identity()));
        List<ItemRack> changed = new ArrayList<>();
        for (UUID itemId : itemIds) {
            ItemRack place = current.get(itemId);
            if (place == null) {
                changed.add(new ItemRack(rack, itemId, by, now));
            } else if (!place.getRackId().equals(rack.getId())) {
                place.moveTo(rack, by, now);
                changed.add(place);
            }
        }
        try {
            places.saveAllAndFlush(changed);
        } catch (DataIntegrityViolationException e) {
            if (causedBy(e, PLACE_KEY)) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                        "Someone else put one of these medicines on a rack just now. Nothing was changed. Try again.");
            }
            throw e;
        }
        return changed.size();
    }

    /** Writes at once, so a code another save took since the check is answered here. */
    private Rack save(Rack rack) {
        try {
            return racks.saveAndFlush(rack);
        } catch (DataIntegrityViolationException e) {
            if (causedBy(e, CODE_INDEX)) {
                throw codeTaken();
            }
            throw e;
        }
    }

    private static boolean causedBy(DataIntegrityViolationException e, String constraint) {
        return String.valueOf(e.getMostSpecificCause().getMessage()).contains(constraint);
    }

    private RackResponse view(UUID tenantId, Rack rack) {
        return mapper.toResponse(rack, branchNames(tenantId).get(rack.getBranchId()), itemCount(tenantId, rack.getId()));
    }

    private long itemCount(UUID tenantId, UUID rackId) {
        return itemCounts(tenantId, List.of(rackId)).getOrDefault(rackId, 0L);
    }

    private Map<UUID, Long> itemCounts(UUID tenantId, List<UUID> rackIds) {
        return rackIds.isEmpty() ? Map.of() : places.countByRack(tenantId, rackIds).stream()
                .collect(Collectors.toMap(ItemRackRepository.Held::getRackId, ItemRackRepository.Held::getTotal));
    }

    private Map<UUID, String> branchNames(UUID tenantId) {
        return branches.branches(tenantId).stream()
                .collect(Collectors.toMap(BranchDirectory.BranchSummary::id, BranchDirectory.BranchSummary::name));
    }

    private static String normaliseCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    /** An empty note is stored as none. */
    private static String note(String note) {
        return note == null || note.isBlank() ? null : SearchText.tidy(note);
    }

    private static Map<String, Object> auditValues(String code, String name, String note, boolean active) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("name", name);
        m.put("note", note);
        m.put("active", active);
        return m;
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_RACK_NOT_FOUND", "This rack doesn't exist.");
    }

    private static MarunthagamException branchNotFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_BRANCH_NOT_FOUND", "This branch doesn't exist.");
    }

    private static MarunthagamException codeTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_RACK_CODE_TAKEN",
                "This branch already has a rack with this code.");
    }
}

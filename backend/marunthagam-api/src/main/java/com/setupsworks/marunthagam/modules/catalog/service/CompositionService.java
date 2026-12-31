package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
import com.setupsworks.marunthagam.modules.catalog.domain.Composition;
import com.setupsworks.marunthagam.modules.catalog.domain.CompositionLine;
import com.setupsworks.marunthagam.modules.catalog.domain.Salt;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateCompositionRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateCompositionRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.CompositionPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.CompositionResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.CompositionMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.CompositionRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.CompositionSpecifications;
import com.setupsworks.marunthagam.modules.catalog.repository.SaltRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compositions (/masters/salts, CAT-15): a set of salts, each with a strength and unit, for example Paracetamol 650 mg +
 * Caffeine 50 mg. The same composition is never stored twice: its identity is the sorted salt : strength : unit of every
 * line, so line order and trailing zeros don't matter. Created and made inactive, not edited: the lines are the
 * composition. The controller checks the permission.
 */
@Service
public class CompositionService {

    /** A sanity limit on salts in one composition, not a pharmacy rule. */
    public static final int MAX_LINES = 10;

    private static final String KEY_INDEX = "ux_composition_tenant_key";

    private final CompositionRepository compositions;
    private final SaltRepository salts;
    private final LookupLists lookups;
    private final CompositionMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    CompositionService(CompositionRepository compositions, SaltRepository salts, LookupLists lookups,
            CompositionMapper mapper, AuditRecorder audit, Clock clock) {
        this.compositions = compositions;
        this.salts = salts;
        this.lookups = lookups;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CompositionPageResponse list(String q, Boolean active, int page, int size) {
        String term = q == null || q.isBlank() ? null : SearchText.tidy(q);
        Page<Composition> found = compositions.findAll(
                CompositionSpecifications.matching(TenantContext.requireTenantId(), term, active),
                Paging.at(page, size));
        Map<String, String> labels = unitLabels();
        return new CompositionPageResponse(found.getContent().stream().map(c -> view(c, labels)).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional
    public CompositionResponse create(CreateCompositionRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        List<CreateCompositionRequest.Line> lines = request.lines();
        if (lines.isEmpty() || lines.size() > MAX_LINES) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_COMPOSITION_LINES_INVALID",
                    "Add between 1 and " + MAX_LINES + " salts.");
        }
        Set<UUID> saltIds = new HashSet<>();
        for (CreateCompositionRequest.Line line : lines) {
            if (!saltIds.add(line.saltId())) {
                throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_COMPOSITION_DUPLICATE_SALT",
                        "Each salt can appear once. Remove the repeated salt.");
            }
        }
        Map<String, String> labels = unitLabels();
        Map<UUID, Salt> own = salts.findByTenantIdAndIdIn(tenantId, saltIds).stream()
                .collect(Collectors.toMap(Salt::getId, Function.identity()));
        List<CompositionLine> checked = lines.stream().map(l -> line(l, labels, own)).toList();
        if (compositions.existsByTenantIdAndKey(tenantId, Composition.keyOf(checked))) {
            throw exists();
        }
        return add(tenantId, checked, labels);
    }

    @Transactional
    public CompositionResponse update(UUID id, UpdateCompositionRequest request, long version) {
        Composition composition = compositions.findForUpdate(TenantContext.requireTenantId(), id)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_COMPOSITION_NOT_FOUND",
                        "This composition doesn't exist."));
        if (composition.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        boolean active = request.active();
        Map<String, String> labels = unitLabels();
        if (composition.isActive() == active) {
            return view(composition, labels); // nothing changed: no new version, no audit entry
        }
        if (active && composition.getLines().stream().anyMatch(l -> !l.getSalt().isActive())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_COMPOSITION_SALT_INACTIVE",
                    "One of its salts is inactive. Make that salt active first.");
        }
        composition.setActive(active, userId(), clock.instant());
        compositions.saveAndFlush(composition);
        CompositionResponse saved = view(composition, labels);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COMPOSITION, id,
                "Changed composition " + saved.name()).before(Map.of("active", !active))
                .after(Map.of("active", active)));
        return saved;
    }

    /** Adds the composition a medicine names, inside that medicine's transaction, unless it is already there. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void addIfMissing(List<CompositionLine> lines) {
        UUID tenantId = TenantContext.requireTenantId();
        if (!compositions.existsByTenantIdAndKey(tenantId, Composition.keyOf(lines))) {
            add(tenantId, lines, unitLabels());
        }
    }

    private static CompositionLine line(CreateCompositionRequest.Line line, Map<String, String> units,
            Map<UUID, Salt> own) {
        String unit = line.unit().trim().toUpperCase(Locale.ROOT);
        if (!units.containsKey(unit)) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_COMPOSITION_UNIT_UNKNOWN",
                    "Choose a unit from the list.");
        }
        if (line.strength().signum() <= 0) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_COMPOSITION_STRENGTH_INVALID",
                    "Strength must be more than zero.");
        }
        Salt salt = own.get(line.saltId());
        if (salt == null) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_SALT_NOT_FOUND", "This salt doesn't exist.");
        }
        if (!salt.isActive()) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_SALT_INACTIVE",
                    salt.getName() + " is inactive. Make it active or remove it.");
        }
        return new CompositionLine(salt, line.strength(), unit);
    }

    /** Writes at once, so a composition another save added since the check is answered here. */
    private CompositionResponse add(UUID tenantId, List<CompositionLine> lines, Map<String, String> labels) {
        Composition composition = new Composition(tenantId, lines, userId(), clock.instant());
        try {
            compositions.saveAndFlush(composition);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(KEY_INDEX)) {
                throw exists();
            }
            throw e;
        }
        CompositionResponse added = view(composition, labels);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COMPOSITION, added.id(),
                "Added composition " + added.name()).after(Map.of("composition", added.name())));
        return added;
    }

    /** The lines by salt name, and the same in words: "Caffeine 50 mg + Paracetamol 650 mg". */
    private CompositionResponse view(Composition composition, Map<String, String> labels) {
        List<CompositionResponse.Line> lines = composition.getLines().stream()
                .sorted(Comparator.comparing((CompositionLine l) -> l.getSalt().getName().toLowerCase(Locale.ROOT))
                        .thenComparing(l -> l.getSalt().getId().toString()))
                .map(l -> mapper.toLine(l, labels.getOrDefault(l.getUnitCode(), l.getUnitCode())))
                .toList();
        String words = lines.stream().map(l -> l.saltName() + " " + l.strength() + " " + l.unitLabel())
                .collect(Collectors.joining(" + "));
        return mapper.toResponse(composition, words, lines);
    }

    private Map<String, String> unitLabels() {
        return lookups.options(SaltService.UNIT_LIST).stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException exists() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_COMPOSITION_EXISTS",
                "This composition is already in the list.");
    }
}

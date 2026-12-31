package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Salt;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateSaltRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateSaltRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.SaltOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.SaltPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.SaltResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.SaltMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.CompositionRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.SaltRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.SaltSpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The salt master (/masters/salts, CAT-15): one active ingredient by name, once per tenant whatever the case or spacing.
 * The controller checks the permission. Never deleted, only made inactive, and not while an active composition uses it.
 * Audited; updates are optimistic (If-Match = version).
 */
@Service
public class SaltService {

    /** The platform list a strength's unit comes from. */
    static final String UNIT_LIST = "strength_unit";

    private static final String NAME_INDEX = "ux_salt_tenant_name";

    private final SaltRepository salts;
    private final CompositionRepository compositions;
    private final LookupLists lookups;
    private final SaltMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    SaltService(SaltRepository salts, CompositionRepository compositions, LookupLists lookups, SaltMapper mapper,
            AuditRecorder audit, Clock clock) {
        this.salts = salts;
        this.compositions = compositions;
        this.lookups = lookups;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SaltOptionsResponse options() {
        return new SaltOptionsResponse(lookups.options(UNIT_LIST).stream().map(mapper::toUnit).toList());
    }

    @Transactional(readOnly = true)
    public SaltPageResponse list(String q, Boolean active, int page, int size) {
        String term = q == null || q.isBlank() ? null : SearchText.tidy(q);
        Page<Salt> found = salts.findAll(SaltSpecifications.matching(TenantContext.requireTenantId(), term, active),
                Paging.at(page, size));
        return new SaltPageResponse(found.getContent().stream().map(mapper::toResponse).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional
    public SaltResponse create(CreateSaltRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = SearchText.tidy(request.name());
        if (salts.nameTaken(tenantId, name, UUID.randomUUID())) {
            throw nameTaken();
        }
        return mapper.toResponse(add(tenantId, name));
    }

    @Transactional
    public SaltResponse update(UUID id, UpdateSaltRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Salt salt = salts.findForUpdate(tenantId, id)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_SALT_NOT_FOUND",
                        "This salt doesn't exist."));
        if (salt.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String name = SearchText.tidy(request.name());
        boolean active = request.active();
        Map<String, Object> before = auditValues(salt.getName(), salt.isActive());
        Map<String, Object> after = auditValues(name, active);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return mapper.toResponse(salt); // nothing changed: no new version, no audit entry
        }
        if (before.containsKey("name") && salts.nameTaken(tenantId, name, id)) {
            throw nameTaken();
        }
        if (salt.isActive() && !active && compositions.activeWithSalt(tenantId, id)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_SALT_IN_ACTIVE_COMPOSITION",
                    "An active composition uses this salt. Make that composition inactive first.");
        }
        salt.change(name, active, userId(), clock.instant());
        save(salt);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALT, id, "Changed salt " + name).before(before)
                .after(after));
        return mapper.toResponse(salt);
    }

    /** The salt a medicine names, active or not, inside that medicine's transaction; a new one if there is none. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Salt findOrAdd(String rawName) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = SearchText.tidy(rawName);
        Optional<Salt> existing = salts.findByName(tenantId, name);
        return existing.isPresent() ? existing.get() : add(tenantId, name);
    }

    private Salt add(UUID tenantId, String name) {
        Salt salt = save(new Salt(tenantId, name, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALT, salt.getId(), "Added salt " + name)
                .after(Map.of("name", name)));
        return salt;
    }

    /** Writes at once, so a name another save took since the check is answered here. */
    private Salt save(Salt salt) {
        try {
            return salts.saveAndFlush(salt);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(NAME_INDEX)) {
                throw nameTaken();
            }
            throw e;
        }
    }

    private static Map<String, Object> auditValues(String name, boolean active) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("active", active);
        return m;
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_SALT_NAME_TAKEN", "This salt is already in the list.");
    }
}

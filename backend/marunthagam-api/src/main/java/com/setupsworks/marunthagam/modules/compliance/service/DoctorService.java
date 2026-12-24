package com.setupsworks.marunthagam.modules.compliance.service;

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
import com.setupsworks.marunthagam.modules.compliance.domain.DoctorRules;
import com.setupsworks.marunthagam.modules.compliance.repository.DoctorStore;
import com.setupsworks.marunthagam.modules.compliance.repository.DoctorStore.Values;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Doctor master (/masters/doctors, PTY-05, PTY-32). Read needs {@code compliance.doctor.view}, change needs
 * {@code compliance.doctor.manage}. Registration number + state council are unique per tenant. Never deleted, only made
 * inactive. Audited; updates are optimistic (If-Match = version).
 */
@Service
public class DoctorService {

    static final String VIEW = "compliance.doctor.view";
    static final String MANAGE = "compliance.doctor.manage";
    private static final int MIN_SEARCH = 2;

    private final DoctorStore store;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    DoctorService(DoctorStore store, TenantFacade tenants, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.tenants = tenants;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record Doctor(UUID id, String name, String qualification, String regNo, String councilState,
            String councilStateName, String specialisation, String clinic, String phone, String line1, String line2,
            String pincode, String stateCode, String stateName, String district, String city, boolean active,
            Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record DoctorPage(List<Doctor> items, int page, int size, long totalItems, int totalPages) {
    }

    public record DoctorState(String code, String name) {
    }

    /** What the form needs that is data, not code: the states (for the council and the address). */
    public record DoctorOptions(List<DoctorState> states) {
    }

    /** The whole set of values (create and PUT) as the client sent them; the service tidies the text. */
    public record DoctorChange(String name, String qualification, String regNo, String councilState,
            String specialisation, String clinic, String phone, String line1, String line2, String pincode,
            String stateCode, String district, String city, boolean active, long version) {
    }

    @Transactional(readOnly = true)
    public DoctorPage list(String q, Boolean active, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String term = DoctorRules.tidy(q);
        if (term != null && term.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " characters to search.").setProperty("field", "q");
        }
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        DoctorStore.Page rows = store.page(tenantId, term, active, (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        Map<String, String> names = new LinkedHashMap<>();
        return new DoctorPage(rows.rows().stream().map(r -> view(r, names)).toList(), page, size, rows.total(),
                totalPages);
    }

    @Transactional(readOnly = true)
    public DoctorOptions options() {
        permissions.require(VIEW);
        return new DoctorOptions(tenants.activeStates().stream().map(s -> new DoctorState(s.code(), s.name())).toList());
    }

    @Transactional
    public Doctor create(DoctorChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Values v = values(c);
        check(tenantId, v, null, null);
        UUID id;
        try {
            id = store.insert(tenantId, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw registrationTaken(); // another save took it between the check and the insert
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DOCTOR, id, "Added doctor " + v.name())
                .after(auditValues(v)));
        return view(store.find(tenantId, id, false).orElseThrow(DoctorService::notFound), new LinkedHashMap<>());
    }

    @Transactional
    public Doctor update(UUID id, DoctorChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        DoctorStore.Row current = store.find(tenantId, id, true).orElseThrow(DoctorService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values next = values(c);
        Map<String, Object> before = auditValues(current.values());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(current, new LinkedHashMap<>()); // nothing changed: no new version, no audit entry
        }
        check(tenantId, next, id, current.values());
        try {
            store.update(tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw registrationTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DOCTOR, id, "Changed doctor " + next.name())
                .before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(DoctorService::notFound), new LinkedHashMap<>());
    }

    private static Values values(DoctorChange c) {
        return new Values(DoctorRules.tidy(c.name()), DoctorRules.tidy(c.qualification()), DoctorRules.tidy(c.regNo()),
                DoctorRules.tidy(c.councilState()), DoctorRules.tidy(c.specialisation()), DoctorRules.tidy(c.clinic()),
                DoctorRules.tidy(c.phone()), DoctorRules.tidy(c.line1()), DoctorRules.tidy(c.line2()),
                DoctorRules.tidy(c.pincode()), DoctorRules.tidy(c.stateCode()), DoctorRules.tidy(c.district()),
                DoctorRules.tidy(c.city()), c.active());
    }

    /** {@code before} null on create. A state saved earlier stays accepted even if it has since ended. */
    private void check(UUID tenantId, Values v, UUID exceptId, Values before) {
        DoctorRules.registration(v.regNo(), v.councilState());
        DoctorRules.address(v.line1(), v.line2(), v.pincode(), v.stateCode(), v.district(), v.city());
        state(v.councilState(), before == null ? null : before.councilState(), "councilState");
        state(v.stateCode(), before == null ? null : before.stateCode(), "stateCode");
        if (v.regNo() != null && store.registrationTaken(tenantId, v.regNo(), v.councilState(), exceptId)) {
            throw registrationTaken();
        }
    }

    private void state(String code, String saved, String field) {
        if (code != null && !code.equals(saved) && !tenants.isActiveState(code)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_STATE_UNKNOWN",
                    "Choose a state from the list.").setProperty("field", field);
        }
    }

    private Doctor view(DoctorStore.Row r, Map<String, String> names) {
        Values v = r.values();
        return new Doctor(r.id(), v.name(), v.qualification(), v.regNo(), v.councilState(),
                stateName(v.councilState(), names), v.specialisation(), v.clinic(), v.phone(), v.line1(), v.line2(),
                v.pincode(), v.stateCode(), stateName(v.stateCode(), names), v.district(), v.city(), v.active(),
                r.updatedAt(), r.version());
    }

    private String stateName(String code, Map<String, String> names) {
        return code == null ? null : names.computeIfAbsent(code, c -> tenants.stateName(c).orElse(c));
    }

    private static Map<String, Object> auditValues(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("qualification", v.qualification());
        m.put("regNo", v.regNo());
        m.put("councilState", v.councilState());
        m.put("specialisation", v.specialisation());
        m.put("clinic", v.clinic());
        m.put("phone", v.phone());
        m.put("line1", v.line1());
        m.put("line2", v.line2());
        m.put("pincode", v.pincode());
        m.put("stateCode", v.stateCode());
        m.put("district", v.district());
        m.put("city", v.city());
        m.put("active", v.active());
        return m;
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_DOCTOR_NOT_FOUND", "This doctor doesn't exist.");
    }

    private static MarunthagamException registrationTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_DOCTOR_REGISTRATION_TAKEN",
                "A doctor with this registration number is already saved for this state council.")
                .setProperty("field", "regNo");
    }
}

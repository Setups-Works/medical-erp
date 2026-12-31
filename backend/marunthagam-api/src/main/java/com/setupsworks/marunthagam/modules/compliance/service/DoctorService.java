package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.domain.Doctor;
import com.setupsworks.marunthagam.modules.compliance.domain.DoctorDetails;
import com.setupsworks.marunthagam.modules.compliance.domain.DoctorRules;
import com.setupsworks.marunthagam.modules.compliance.dto.request.DoctorRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.DoctorOptionsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.DoctorPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.DoctorResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.ComplianceInputMapper;
import com.setupsworks.marunthagam.modules.compliance.mapper.DoctorMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.DoctorRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.DoctorSpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Doctor master (/masters/doctors, PTY-05, PTY-32). The controller checks the
 * permission. Registration number + state council are unique per tenant. Never deleted, only made
 * inactive. Audited; updates are optimistic (If-Match = version).
 */
@Service
public class DoctorService {

    private static final String REGISTRATION_INDEX = "ux_doctor_tenant_registration";
    private static final int MIN_SEARCH = 2;

    private final DoctorRepository doctors;
    private final DoctorMapper mapper;
    private final ComplianceInputMapper input;
    private final TenantFacade tenants;
    private final AuditRecorder audit;
    private final Clock clock;

    DoctorService(DoctorRepository doctors, DoctorMapper mapper, ComplianceInputMapper input,
            TenantFacade tenants, AuditRecorder audit,
            Clock clock) {
        this.doctors = doctors;
        this.mapper = mapper;
        this.input = input;
        this.tenants = tenants;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DoctorPageResponse list(String q, Boolean active, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String term = DoctorRules.tidy(q);
        if (term != null && term.length() < MIN_SEARCH) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " characters to search.").setProperty("field", "q");
        }
        Page<Doctor> found = doctors.findAll(DoctorSpecifications.matching(tenantId, term, active), Paging.at(page, size));
        Map<String, String> names = new LinkedHashMap<>();
        return new DoctorPageResponse(found.getContent().stream().map(d -> response(d, names)).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public DoctorOptionsResponse options() {
        return new DoctorOptionsResponse(tenants.activeStates().stream().map(s -> new DoctorOptionsResponse.State(s.code(), s.name())).toList());
    }

    @Transactional
    public DoctorResponse create(DoctorRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        DoctorDetails details = input.toNew(request);
        check(tenantId, details, UUID.randomUUID(), null);
        Doctor added = save(new Doctor(tenantId, details, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DOCTOR, added.getId(),
                "Added doctor " + details.name()).after(auditValues(details)));
        return response(added, new LinkedHashMap<>());
    }

    @Transactional
    public DoctorResponse update(UUID id, DoctorRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Doctor doctor = doctors.findForUpdate(tenantId, id).orElseThrow(DoctorService::notFound);
        if (doctor.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        DoctorDetails next = input.toChanged(request);
        Map<String, Object> before = auditValues(doctor.getDetails());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return response(doctor, new LinkedHashMap<>()); // nothing changed: no new version, no audit entry
        }
        check(tenantId, next, id, doctor.getDetails());
        doctor.change(next, userId(), clock.instant());
        save(doctor);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DOCTOR, id, "Changed doctor " + next.name())
                .before(before).after(after));
        return response(doctor, new LinkedHashMap<>());
    }

    /** Writes at once, so a registration number another save took between the check and this one is answered here. */
    private Doctor save(Doctor doctor) {
        try {
            return doctors.saveAndFlush(doctor);
        } catch (DataIntegrityViolationException e) {
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.contains(REGISTRATION_INDEX)) {
                throw registrationTaken();
            }
            throw e;
        }
    }

    /** {@code before} null on create. A state saved earlier stays accepted even if it has since ended. */
    private void check(UUID tenantId, DoctorDetails v, UUID exceptId, DoctorDetails before) {
        DoctorRules.registration(v.regNo(), v.councilState());
        DoctorRules.address(v.line1(), v.line2(), v.pincode(), v.stateCode(), v.district(), v.city());
        state(v.councilState(), before == null ? null : before.councilState(), "councilState");
        state(v.stateCode(), before == null ? null : before.stateCode(), "stateCode");
        if (v.regNo() != null && doctors.registrationTaken(tenantId, v.regNo(), v.councilState(), exceptId)) {
            throw registrationTaken();
        }
    }

    private void state(String code, String saved, String field) {
        if (code != null && !code.equals(saved) && !tenants.isActiveState(code)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_STATE_UNKNOWN",
                    "Choose a state from the list.").setProperty("field", field);
        }
    }

    private DoctorResponse response(Doctor doctor, Map<String, String> names) {
        return mapper.toResponse(doctor, stateName(doctor.getDetails().councilState(), names),
                stateName(doctor.getDetails().stateCode(), names));
    }

    private String stateName(String code, Map<String, String> names) {
        return code == null ? null : names.computeIfAbsent(code, c -> tenants.stateName(c).orElse(c));
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static Map<String, Object> auditValues(DoctorDetails v) {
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
        return new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_DOCTOR_NOT_FOUND", "This doctor doesn't exist.");
    }

    private static MarunthagamException registrationTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_DOCTOR_REGISTRATION_TAKEN",
                "A doctor with this registration number is already saved for this state council.")
                .setProperty("field", "regNo");
    }
}

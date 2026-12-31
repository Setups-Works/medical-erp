package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.domain.Pharmacist;
import com.setupsworks.marunthagam.modules.compliance.domain.PharmacistDetails;
import com.setupsworks.marunthagam.modules.compliance.domain.PharmacistRules;
import com.setupsworks.marunthagam.modules.compliance.dto.request.PharmacistRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PharmacistOptionsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PharmacistPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PharmacistResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.ComplianceInputMapper;
import com.setupsworks.marunthagam.modules.compliance.mapper.PharmacistMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.PharmacistRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PharmacistSpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Pharmacist master (/compliance/pharmacists, CMP-04). The controller checks the permission. Registration number +
 * state council are unique per tenant. Never deleted, only made inactive. Audited; updates are optimistic (If-Match = version). The valid-until date is a record that only
 * produces an "expired / expires soon" mark; nothing is ever blocked by it.
 */
@Service
public class PharmacistService {

    private static final String REGISTRATION_INDEX = "ux_pharmacist_tenant_registration";
    private static final String LOGIN_INDEX = "ux_pharmacist_tenant_user";
    static final String MANAGE = "compliance.pharmacist.manage";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final PharmacistRepository pharmacists;
    private final PharmacistMapper mapper;
    private final ComplianceInputMapper input;
    private final TenantFacade tenants;
    private final BranchDirectory branches;
    private final PharmacistProperties props;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Clock clock;

    PharmacistService(PharmacistRepository pharmacists, PharmacistMapper mapper, ComplianceInputMapper input,
            TenantFacade tenants, BranchDirectory branches, PharmacistProperties props, PermissionChecker permissions,
            AuditRecorder audit, AuditPeople people, Clock clock) {
        this.pharmacists = pharmacists;
        this.mapper = mapper;
        this.input = input;
        this.tenants = tenants;
        this.branches = branches;
        this.props = props;
        this.permissions = permissions;
        this.audit = audit;
        this.people = people;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PharmacistPageResponse list(String q, String status, UUID branchId, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String term = PharmacistRules.tidy(q);
        if (term != null && term.length() < props.minSearchLength()) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_SEARCH_TOO_SHORT",
                    "Type at least " + props.minSearchLength() + " characters to search.").setProperty("field", "q");
        }
        Boolean active = switch (status == null ? "ACTIVE" : status) {
            case "ACTIVE" -> Boolean.TRUE;
            case "INACTIVE" -> Boolean.FALSE;
            case "ALL" -> null;
            default -> throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_PHARMACIST_STATUS_INVALID",
                    "Choose Active, Inactive or All.").setProperty("field", "status");
        };
        LocalDate today = today();
        Page<Pharmacist> found = pharmacists.findAll(
                PharmacistSpecifications.matching(tenantId, term, active, branchId), Paging.at(page, size));
        PharmacistRepository.Counts counts = pharmacists.counts(tenantId, SearchText.contains(term == null ? "" : term),
                branchId == null, branchId == null ? tenantId : branchId, today, today.plusDays(props.expiryWarningDays()));
        return new PharmacistPageResponse(responses(tenantId, found.getContent()), page, size, found.getTotalElements(),
                found.getTotalPages(), mapper.toSummary(counts));
    }

    @Transactional(readOnly = true)
    public PharmacistOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        return new PharmacistOptionsResponse(
                tenants.activeStates().stream().map(s -> new PharmacistOptionsResponse.State(s.code(), s.name())).toList(),
                branches.branches(tenantId).stream().map(b -> new PharmacistOptionsResponse.Branch(b.id(), b.name(), b.code()))
                        .toList(),
                permissions.has(MANAGE) ? people.names(tenantId).entrySet().stream().map(e -> new PharmacistOptionsResponse.Login(e.getKey(), e.getValue()))
                        .sorted(java.util.Comparator.comparing(PharmacistOptionsResponse.Login::name, String.CASE_INSENSITIVE_ORDER)).toList() : List.of(),
                new PharmacistOptionsResponse.Limits(100, 40, 40, 200, props.expiryWarningDays(), props.minSearchLength(),
                        props.earliestValidUntil(), today.plusYears(props.maxFutureYears())));
    }

    @Transactional(readOnly = true)
    public PharmacistResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return response(tenantId, pharmacists.findByTenantIdAndId(tenantId, id)
                .orElseThrow(PharmacistService::notFound));
    }

    @Transactional
    public PharmacistResponse create(PharmacistRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        PharmacistDetails details = input.toNew(request);
        check(tenantId, details, UUID.randomUUID(), null);
        Pharmacist added = save(new Pharmacist(tenantId, details, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PHARMACIST, added.getId(),
                "Added pharmacist " + details.name()).after(auditValues(details)));
        return response(tenantId, added);
    }

    @Transactional
    public PharmacistResponse update(UUID id, PharmacistRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Pharmacist pharmacist = pharmacists.findForUpdate(tenantId, id).orElseThrow(PharmacistService::notFound);
        if (pharmacist.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        PharmacistDetails next = input.toChanged(request);
        Map<String, Object> before = auditValues(pharmacist.getDetails());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return response(tenantId, pharmacist); // nothing changed: no new version, no audit entry
        }
        check(tenantId, next, id, pharmacist.getDetails());
        pharmacist.change(next, userId(), clock.instant());
        save(pharmacist);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PHARMACIST, id, "Changed pharmacist " + next.name())
                .before(before).after(after));
        return response(tenantId, pharmacist);
    }

    /** Writes at once, so a registration number another save took between the check and this one is answered here. */
    private Pharmacist save(Pharmacist pharmacist) {
        try {
            return pharmacists.saveAndFlush(pharmacist);
        } catch (DataIntegrityViolationException e) {
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.contains(REGISTRATION_INDEX)) {
                throw registrationTaken();
            }
            if (cause.contains(LOGIN_INDEX)) {
                throw loginTaken();
            }
            throw e;
        }
    }

    /** {@code before} null on create. A state, branch or date saved earlier stays accepted even if it has since ended. */
    private void check(UUID tenantId, PharmacistDetails v, UUID exceptId, PharmacistDetails before) {
        if (v.name() == null) {
            throw field("COMPLIANCE_PHARMACIST_REQUIRED", "name", "Enter the pharmacist's name.");
        }
        if (v.regNo() == null) {
            throw field("COMPLIANCE_PHARMACIST_REQUIRED", "regNo", "Enter the registration number.");
        }
        if (v.councilState() == null) {
            throw field("COMPLIANCE_PHARMACIST_REQUIRED", "councilState",
                    "Choose the state council that issued this registration number.");
        }
        if (!v.councilState().equals(before == null ? null : before.councilState())
                && !tenants.isActiveState(v.councilState())) {
            throw field("COMPLIANCE_STATE_UNKNOWN", "councilState", "Choose a state from the list.");
        }
        if (v.branchId() != null && !v.branchId().equals(before == null ? null : before.branchId())) {
            Set<UUID> own = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id)
                    .collect(Collectors.toSet());
            if (!own.contains(v.branchId())) {
                throw field("COMPLIANCE_BRANCH_UNAVAILABLE", "branchId", "Choose a branch from the list.");
            }
        }
        LocalDate until = v.validUntil();
        if (until != null && !until.equals(before == null ? null : before.validUntil())
                && (until.isBefore(props.earliestValidUntil())
                        || until.isAfter(today().plusYears(props.maxFutureYears())))) {
            throw field("COMPLIANCE_PHARMACIST_DATE_INVALID", "validUntil",
                    "Enter a valid-until date between " + props.earliestValidUntil() + " and "
                            + today().plusYears(props.maxFutureYears()) + ".");
        }
        if (v.userId() != null && !v.userId().equals(before == null ? null : before.userId())
                && !people.names(tenantId).containsKey(v.userId())) {
            throw field("COMPLIANCE_PHARMACIST_LOGIN_UNKNOWN", "userId", "Choose a person from the list.");
        }
        if (v.userId() != null && pharmacists.loginTaken(tenantId, v.userId(), exceptId)) {
            throw loginTaken();
        }
        if (pharmacists.registrationTaken(tenantId, v.regNo(), v.councilState(), exceptId)) {
            throw registrationTaken();
        }
    }

    private PharmacistResponse response(UUID tenantId, Pharmacist pharmacist) {
        return responses(tenantId, List.of(pharmacist)).getFirst();
    }

    /** Branch and login names are read once, however long the page is. */
    private List<PharmacistResponse> responses(UUID tenantId, List<Pharmacist> page) {
        LocalDate today = today();
        UUID me = userId();
        Map<String, String> states = new LinkedHashMap<>();
        Map<UUID, String> branchNames = page.stream().allMatch(p -> p.getDetails().branchId() == null) ? Map.of()
                : branches.branches(tenantId).stream()
                        .collect(Collectors.toMap(BranchDirectory.BranchSummary::id, BranchDirectory.BranchSummary::name));
        Map<UUID, String> logins = page.stream().allMatch(p -> p.getDetails().userId() == null) ? Map.of()
                : people.names(tenantId);
        return page.stream().map(p -> {
            PharmacistDetails d = p.getDetails();
            PharmacistRules.Expiry expiry = PharmacistRules.expiry(d.validUntil(), today, props.expiryWarningDays());
            // Only an active pharmacist is marked: an inactive one is not on the list billing chooses from.
            String mark = expiry == null || !d.active() ? null : expiry.name();
            return mapper.toResponse(p, states.computeIfAbsent(d.councilState(), c -> tenants.stateName(c).orElse(c)),
                    d.branchId() == null ? null : branchNames.get(d.branchId()), mark,
                    d.userId() == null ? null : logins.get(d.userId()), d.userId() != null && d.userId().equals(me));
        }).toList();
    }

    /** The pharmacy's day (Asia/Kolkata), as the banned-drug dates. */
    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static Map<String, Object> auditValues(PharmacistDetails v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("regNo", v.regNo());
        m.put("councilState", v.councilState());
        m.put("qualification", v.qualification());
        m.put("phone", v.phone());
        m.put("branchId", v.branchId() == null ? null : v.branchId().toString());
        m.put("validUntil", v.validUntil() == null ? null : v.validUntil().toString());
        m.put("notes", v.notes());
        m.put("active", v.active());
        m.put("userId", v.userId() == null ? null : v.userId().toString());
        return m;
    }

    private static MarunthagamException field(String code, String field, String message) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, code, message).setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_PHARMACIST_NOT_FOUND",
                "This pharmacist doesn't exist.");
    }

    private static MarunthagamException loginTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_PHARMACIST_LOGIN_TAKEN",
                "This login is already linked to another pharmacist.").setProperty("field", "userId");
    }

    private static MarunthagamException registrationTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_PHARMACIST_REGISTRATION_TAKEN",
                "A pharmacist with this registration number is already saved for this state council.")
                .setProperty("field", "regNo");
    }
}

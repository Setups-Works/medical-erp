package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.domain.PharmacistRules;
import com.setupsworks.marunthagam.modules.compliance.repository.PharmacistStore;
import com.setupsworks.marunthagam.modules.compliance.repository.PharmacistStore.Values;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Pharmacist master (/compliance/pharmacists, CMP-04). Read needs {@code compliance.pharmacist.view}, change needs
 * {@code compliance.pharmacist.manage}. Registration number + state council are unique per tenant. Never deleted, only
 * made inactive. Audited; updates are optimistic (If-Match = version). The valid-until date is a record that only
 * produces an "expired / expires soon" mark; nothing is ever blocked by it.
 */
@Service
public class PharmacistService {

    static final String VIEW = "compliance.pharmacist.view";
    static final String MANAGE = "compliance.pharmacist.manage";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final PharmacistStore store;
    private final TenantFacade tenants;
    private final BranchDirectory branches;
    private final PharmacistProperties props;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Clock clock;


    PharmacistService(PharmacistStore store, TenantFacade tenants, BranchDirectory branches,
            PharmacistProperties props, PermissionChecker permissions, AuditRecorder audit, AuditPeople people,
            Clock clock) {
        this.store = store;
        this.tenants = tenants;
        this.branches = branches;
        this.props = props;
        this.permissions = permissions;
        this.audit = audit;
        this.people = people;
        this.clock = clock;
    }

    /**
     * {@code expiry} is EXPIRED, EXPIRING or null; {@code status} is ACTIVE or INACTIVE. {@code userId} is the login this
     * pharmacist uses, {@code mine} says it is the caller's own.
     */
    public record Pharmacist(UUID id, String name, String regNo, String councilState, String councilStateName,
            String qualification, String phone, UUID branchId, String branchName, LocalDate validUntil,
            String expiry, String notes, String status, UUID userId, String userName, boolean mine, Instant updatedAt,
            long version) {
    }

    public record PharmacistSummary(long active, long inactive, long expiring, long expired) {
    }

    /** API_GUIDELINES.md page envelope plus the counts of the whole (searched, branch-filtered) list. */
    public record PharmacistPage(List<Pharmacist> items, int page, int size, long totalItems, int totalPages,
            PharmacistSummary summary) {
    }

    public record PharmacistState(String code, String name) {
    }

    public record PharmacistBranch(UUID id, String name, String code) {
    }

    public record PharmacistLimits(int nameMax, int regNoMax, int qualificationMax, int notesMax,
            int expiryWarningDays, int minSearchLength, LocalDate earliestValidUntil, LocalDate latestValidUntil) {
    }

    /** A person who signs in, to link a pharmacist to; only given to someone who may change pharmacists. */
    public record PharmacistLogin(UUID id, String name) {
    }

    /** What the form needs that is data, not code: states, branches and the limits. */
    public record PharmacistOptions(List<PharmacistState> states, List<PharmacistBranch> branches,
            List<PharmacistLogin> logins, PharmacistLimits limits) {
    }

    /** The whole set of values (create and PUT) as the client sent them; the service tidies the text. */
    public record PharmacistChange(String name, String regNo, String councilState, String qualification, String phone,
            UUID branchId, LocalDate validUntil, String notes, boolean active, UUID userId, long version) {
    }

    @Transactional(readOnly = true)
    public PharmacistPage list(String q, String status, UUID branchId, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String term = PharmacistRules.tidy(q);
        if (term != null && term.length() < props.minSearchLength()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_SEARCH_TOO_SHORT",
                    "Type at least " + props.minSearchLength() + " characters to search.").setProperty("field", "q");
        }
        Boolean active = switch (status == null ? "ACTIVE" : status) {
            case "ACTIVE" -> Boolean.TRUE;
            case "INACTIVE" -> Boolean.FALSE;
            case "ALL" -> null;
            default -> throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_PHARMACIST_STATUS_INVALID",
                    "Choose Active, Inactive or All.").setProperty("field", "status");
        };
        LocalDate today = today();
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        PharmacistStore.Page rows = store.page(tenantId, term, active, branchId,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        PharmacistStore.Counts c = store.counts(tenantId, term, branchId, today, props.expiryWarningDays());
        Map<String, String> states = new LinkedHashMap<>();
        Map<UUID, String> names = branchNames(tenantId);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new PharmacistPage(rows.rows().stream().map(r -> view(r, today, states, names)).toList(), page, size,
                rows.total(), totalPages, new PharmacistSummary(c.active(), c.inactive(), c.expiring(), c.expired()));
    }

    @Transactional(readOnly = true)
    public PharmacistOptions options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        return new PharmacistOptions(
                tenants.activeStates().stream().map(s -> new PharmacistState(s.code(), s.name())).toList(),
                branches.branches(tenantId).stream().map(b -> new PharmacistBranch(b.id(), b.name(), b.code()))
                        .toList(),
                permissions.has(MANAGE) ? people.names(tenantId).entrySet().stream().map(e -> new PharmacistLogin(e.getKey(), e.getValue()))
                        .sorted(java.util.Comparator.comparing(PharmacistLogin::name, String.CASE_INSENSITIVE_ORDER)).toList() : List.of(),
                new PharmacistLimits(100, 40, 40, 200, props.expiryWarningDays(), props.minSearchLength(),
                        props.earliestValidUntil(), today.plusYears(props.maxFutureYears())));
    }

    @Transactional(readOnly = true)
    public Pharmacist get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return view(store.find(tenantId, id, false).orElseThrow(PharmacistService::notFound), today(),
                new LinkedHashMap<>(), branchNames(tenantId));
    }

    @Transactional
    public Pharmacist create(PharmacistChange c) {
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
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PHARMACIST, id, "Added pharmacist " + v.name())
                .after(auditValues(v)));
        return view(store.find(tenantId, id, false).orElseThrow(PharmacistService::notFound), today(),
                new LinkedHashMap<>(), branchNames(tenantId));
    }

    @Transactional
    public Pharmacist update(UUID id, PharmacistChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        PharmacistStore.Row current = store.find(tenantId, id, true).orElseThrow(PharmacistService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values next = values(c);
        Map<String, Object> before = auditValues(current.values());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        Map<UUID, String> names = branchNames(tenantId);
        if (before.isEmpty()) {
            return view(current, today(), new LinkedHashMap<>(), names); // unchanged: no new version, no audit entry
        }
        check(tenantId, next, id, current.values());
        try {
            store.update(tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw registrationTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PHARMACIST, id,
                "Changed pharmacist " + next.name()).before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(PharmacistService::notFound), today(),
                new LinkedHashMap<>(), names);
    }

    private static Values values(PharmacistChange c) {
        return new Values(PharmacistRules.tidy(c.name()), PharmacistRules.tidy(c.regNo()),
                PharmacistRules.tidy(c.councilState()), PharmacistRules.tidy(c.qualification()),
                PharmacistRules.tidy(c.phone()), c.branchId(), c.validUntil(), PharmacistRules.tidy(c.notes()),
                c.active(), c.userId());
    }

    /** {@code before} null on create. A state, branch or date saved earlier stays accepted even if it has since ended. */
    private void check(UUID tenantId, Values v, UUID exceptId, Values before) {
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
        if (v.userId() != null && store.loginTaken(tenantId, v.userId(), exceptId)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_PHARMACIST_LOGIN_TAKEN",
                    "This login is already linked to another pharmacist.").setProperty("field", "userId");
        }
        if (store.registrationTaken(tenantId, v.regNo(), v.councilState(), exceptId)) {
            throw registrationTaken();
        }
    }

    private Pharmacist view(PharmacistStore.Row r, LocalDate today, Map<String, String> states,
            Map<UUID, String> branchNames) {
        Values v = r.values();
        PharmacistRules.Expiry expiry = PharmacistRules.expiry(v.validUntil(), today, props.expiryWarningDays());
        // Only an active pharmacist is marked: an inactive one is not on the list billing chooses from.
        String mark = expiry == null || !v.active() ? null : expiry.name();
        return new Pharmacist(r.id(), v.name(), v.regNo(), v.councilState(),
                states.computeIfAbsent(v.councilState(), c -> tenants.stateName(c).orElse(c)), v.qualification(),
                v.phone(), v.branchId(), v.branchId() == null ? null : branchNames.get(v.branchId()), v.validUntil(),
                mark, v.notes(), v.active() ? "ACTIVE" : "INACTIVE", v.userId(),
                v.userId() == null ? null : people.names(TenantContext.requireTenantId()).get(v.userId()),
                v.userId() != null && v.userId().equals(TenantContext.userId().orElse(null)), r.updatedAt(), r.version());
    }

    private Map<UUID, String> branchNames(UUID tenantId) {
        return branches.branches(tenantId).stream()
                .collect(Collectors.toMap(BranchDirectory.BranchSummary::id, BranchDirectory.BranchSummary::name));
    }

    /** The pharmacy's day (Asia/Kolkata), as the banned-drug dates. */
    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private static Map<String, Object> auditValues(Values v) {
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
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message).setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_PHARMACIST_NOT_FOUND",
                "This pharmacist doesn't exist.");
    }

    private static MarunthagamException registrationTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_PHARMACIST_REGISTRATION_TAKEN",
                "A pharmacist with this registration number is already saved for this state council.")
                .setProperty("field", "regNo");
    }
}

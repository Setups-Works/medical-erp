package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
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
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup;
import com.setupsworks.marunthagam.modules.sales.domain.IncentiveType;
import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;
import com.setupsworks.marunthagam.modules.sales.domain.SaleItem;
import com.setupsworks.marunthagam.modules.sales.domain.SaleManufacturer;
import com.setupsworks.marunthagam.modules.sales.domain.SalesTarget;
import com.setupsworks.marunthagam.modules.sales.domain.SalesTargetRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesTargetRules.Slab;
import com.setupsworks.marunthagam.modules.sales.domain.Salesman;
import com.setupsworks.marunthagam.modules.sales.domain.TargetMeasure;
import com.setupsworks.marunthagam.modules.sales.domain.TargetProgress;
import com.setupsworks.marunthagam.modules.sales.domain.TargetScope;
import com.setupsworks.marunthagam.modules.sales.domain.TargetState;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesTargetCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesTargetScopeFilter;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesTargetSlabRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesTargetUpdateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetChoiceResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetLeaderResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetLeaderboardResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesTargetResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesTargetMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.modules.sales.repository.SalesTargetRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalesTargetRepository.Achieved;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales targets and incentives (/wholesale/targets, WHS-22): a target for a salesman, an area, a company or a medicine
 * between two dates, how much of it is sold, what its slabs pay the salesman, and the salesmen ranked by achievement.
 * The incentive is a figure to pay from; it
 * posts nothing. What a target is about is fixed once saved; its number, dates, slabs and notes can change.
 */
@Service
public class SalesTargetService {

    @ConfigurationProperties("meno.sales.target")
    public record Properties(@DefaultValue("732") int maxDays) {
    }

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int MIN_SEARCH = 2;

    /** The dates and words a list is narrowed to. */
    private record Filter(LocalDate from, LocalDate to, String pattern) {
    }

    private final SalesTargetRepository targets;
    private final SalesTargetMapper mapper;
    private final SaleReferences references;
    private final SalesmanLookup salesmen;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final Properties properties;
    private final AuditRecorder audit;
    private final Clock clock;

    SalesTargetService(SalesTargetRepository targets, SalesTargetMapper mapper, SaleReferences references, SalesmanLookup salesmen,
            CatalogFacade catalog, BranchDirectory branches, Properties properties, AuditRecorder audit, Clock clock) {
        this.targets = targets;
        this.mapper = mapper;
        this.references = references;
        this.salesmen = salesmen;
        this.catalog = catalog;
        this.branches = branches;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SalesTargetPageResponse list(LocalDate from, LocalDate to, SalesTargetScopeFilter scope, UUID salesmanId, String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        Filter f = filter(from, to, q);
        Page<SalesTarget> found = targets.search(tenantId, f.from(), f.to(), scope == null ? List.of(TargetScope.values()) : List.of(TargetScope.valueOf(scope.name())),
                salesmanId == null, salesmanId == null ? SalesTargetRepository.ANYONE : salesmanId, f.pattern(), Paging.at(page, size));
        return new SalesTargetPageResponse(f.from(), f.to(), views(tenantId, found.getContent()), page, size, found.getTotalElements(),
                found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public SalesTargetResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return view(tenantId, targets.findByTenantIdAndId(tenantId, id).orElseThrow(SalesTargetService::missing));
    }

    @Transactional(readOnly = true)
    public SalesTargetOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        return new SalesTargetOptionsResponse(salesmen.activeSalesmen(tenantId).stream().map(s -> new SalesTargetChoiceResponse(s.id(), s.name())).toList(),
                branches.open(tenantId).stream().map(b -> new SalesTargetChoiceResponse(b.id(), b.name())).toList(), targets.findAreas(tenantId));
    }

    /** Salesmen with a target touching the dates, best average first. Each target counts over its own whole period. */
    @Transactional(readOnly = true)
    public SalesTargetLeaderboardResponse leaderboard(LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.requireTenantId();
        Filter f = filter(from, to, null);
        Map<UUID, List<SalesTargetResponse>> bySalesman = new LinkedHashMap<>();
        views(tenantId, targets.findWithSalesman(tenantId, f.from(), f.to())).forEach(v -> bySalesman.computeIfAbsent(v.salesmanId(), k -> new ArrayList<>()).add(v));
        record Score(SalesTargetResponse first, int targets, int reached, BigDecimal average, BigDecimal incentive) {
        }
        List<Score> scores = new ArrayList<>(bySalesman.values().stream().map(vs -> {
            BigDecimal sum = vs.stream().map(v -> new BigDecimal(v.percent())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal pays = vs.stream().filter(v -> v.incentive() != null).map(v -> new BigDecimal(v.incentive())).reduce(BigDecimal.ZERO, BigDecimal::add);
            return new Score(vs.getFirst(), vs.size(), (int) vs.stream().filter(SalesTargetResponse::reached).count(),
                    sum.divide(BigDecimal.valueOf(vs.size()), 2, RoundingMode.DOWN), pays);
        }).toList());
        // Stable: salesmen on the same average stay in name order.
        scores.sort(Comparator.comparing(Score::average).reversed());
        List<SalesTargetLeaderResponse> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < scores.size(); i++) {
            Score s = scores.get(i);
            int rank = i > 0 && scores.get(i - 1).average().compareTo(s.average()) == 0 ? items.get(i - 1).rank() : i + 1;
            items.add(new SalesTargetLeaderResponse(rank, s.first().salesmanId(), s.first().salesmanName(), s.targets(), s.reached(), s.average().toPlainString(), two(s.incentive())));
            total = total.add(s.incentive());
        }
        return new SalesTargetLeaderboardResponse(f.from(), f.to(), items, two(total));
    }

    @Transactional
    public SalesTargetResponse create(SalesTargetCreateRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesTarget.Subject subject = subject(tenantId, in);
        SalesTarget made = new SalesTarget(tenantId, subject, terms(in.salesmanId(), in.measure(), in.target(), in.from(), in.to(),
                in.incentiveType(), in.slabs(), in.notes()), TenantContext.userId().orElse(null), clock.instant());
        save(made);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_TARGET, made.getId(), "Set a sales target for " + made.getName())
                .after(snapshot(made)));
        return view(tenantId, made);
    }

    @Transactional
    public SalesTargetResponse update(UUID id, SalesTargetUpdateRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesTarget target = current(tenantId, id, version);
        SalesTarget.Terms next = terms(target.getSalesmanId(), target.getMeasure(), in.target(), in.from(), in.to(), in.incentiveType(),
                in.slabs(), in.notes());
        if (snapshot(target.terms()).equals(snapshot(next))) {
            return view(tenantId, target); // nothing changed: no new version, no audit entry
        }
        Map<String, Object> before = snapshot(target);
        target.change(next, TenantContext.userId().orElse(null), clock.instant());
        save(target);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_TARGET, id, "Changed the sales target for " + target.getName())
                .before(before).after(snapshot(target)));
        return view(tenantId, target);
    }

    @Transactional
    public void delete(UUID id, long version) {
        SalesTarget target = current(TenantContext.requireTenantId(), id, version);
        Map<String, Object> before = snapshot(target);
        targets.delete(target);
        targets.flush();
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.SALES_TARGET, id, "Removed the sales target for " + before.get("for"))
                .before(before));
    }

    private void save(SalesTarget target) {
        try {
            if (target.isNew()) {
                targets.save(target);
            }
            targets.flush();
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("ux_sales_target_same")) {
                throw duplicate();
            }
            throw e;
        }
    }

    // ---------------------------------------------------------------- rules

    private SalesTarget.Subject subject(UUID tenantId, SalesTargetCreateRequest in) {
        TargetScope scope = in.scope();
        if (scope == TargetScope.SALESMAN && in.salesmanId() == null) {
            throw invalid("SALES_TARGET_SALESMAN_INVALID", "Choose a salesman.", "salesmanId");
        }
        if (in.salesmanId() != null && !salesmen.find(tenantId, in.salesmanId()).map(SalesmanLookup.SalesmanRef::active).orElse(false)) {
            throw invalid("SALES_TARGET_SALESMAN_INVALID", "Choose an active salesman.", "salesmanId");
        }
        if (in.measure() == TargetMeasure.QTY && scope != TargetScope.PRODUCT) {
            throw invalid("SALES_TARGET_MEASURE_INVALID", "Only a medicine's target can be in packs.", "measure");
        }
        if (in.branchId() != null && branches.branches(tenantId).stream().noneMatch(b -> b.id().equals(in.branchId()))) {
            throw invalid("SALES_TARGET_BRANCH_INVALID", "This branch doesn't exist.", "branchId");
        }
        String area = null;
        if (scope == TargetScope.AREA) {
            String asked = in.area() == null ? "" : in.area().trim();
            area = targets.findAreas(tenantId).stream().filter(a -> a.equalsIgnoreCase(asked)).findFirst()
                    .orElseThrow(() -> invalid("SALES_TARGET_AREA_INVALID", "Choose an area where you have customers.", "area"));
        }
        if (scope == TargetScope.COMPANY && (in.manufacturerId() == null || catalog.manufacturerName(in.manufacturerId()).isEmpty())) {
            throw invalid("SALES_TARGET_COMPANY_INVALID", "Choose a company.", "manufacturerId");
        }
        if (scope == TargetScope.PRODUCT && (in.itemId() == null || !catalog.findItem(in.itemId()).map(CatalogFacade.ItemRef::active).orElse(false))) {
            throw invalid("SALES_TARGET_ITEM_INVALID", "Choose an active medicine.", "itemId");
        }
        return new SalesTarget.Subject(scope, references.of(Salesman.class, in.salesmanId()), area,
                references.of(SaleManufacturer.class, scope == TargetScope.COMPANY ? in.manufacturerId() : null),
                references.of(SaleItem.class, scope == TargetScope.PRODUCT ? in.itemId() : null),
                references.of(SaleBranch.class, in.branchId()), in.measure());
    }

    private SalesTarget.Terms terms(UUID salesmanId, TargetMeasure measure, String amount, LocalDate from, LocalDate to,
            IncentiveType incentive, List<SalesTargetSlabRequest> slabs, String note) {
        BigDecimal target = SalesTargetRules.amount(amount);
        if (target == null) {
            throw invalid("SALES_TARGET_AMOUNT_INVALID", SalesTargetRules.AMOUNT_MESSAGE, "target");
        }
        if (to.isBefore(from)) {
            throw invalid("SALES_TARGET_DATES_INVALID", "The last day can't be before the first day.", "to");
        }
        if (days(from, to) > properties.maxDays()) {
            throw invalid("SALES_TARGET_DATES_INVALID", "A target can run for at most " + properties.maxDays() + " days.", "to");
        }
        String notes = note == null || note.isBlank() ? null : note.trim();
        return new SalesTarget.Terms(target, from, to, incentive, slabs(salesmanId, measure, incentive, slabs), notes);
    }

    private static List<Slab> slabs(UUID salesmanId, TargetMeasure measure, IncentiveType type, List<SalesTargetSlabRequest> given) {
        List<SalesTargetSlabRequest> asked = given == null ? List.of() : given;
        if (type == null) {
            if (!asked.isEmpty()) {
                throw invalid("SALES_TARGET_INCENTIVE_INVALID", "Choose how the incentive is worked out.", "incentiveType");
            }
            return List.of();
        }
        if (salesmanId == null) {
            throw invalid("SALES_TARGET_INCENTIVE_INVALID", "An incentive needs a salesman to pay it to.", "incentiveType");
        }
        if (type == IncentiveType.PERCENT_BAND && measure == TargetMeasure.QTY) {
            throw invalid("SALES_TARGET_INCENTIVE_INVALID", "A percent per slab needs a target in rupees.", "incentiveType");
        }
        if (asked.isEmpty()) {
            throw invalid("SALES_TARGET_SLAB_INVALID", "Add at least one slab.", "slabs");
        }
        List<Slab> slabs = new ArrayList<>();
        Set<BigDecimal> starts = new HashSet<>();
        for (int i = 0; i < asked.size(); i++) {
            BigDecimal from = SalesTargetRules.amount(asked.get(i).fromPercent());
            if (!SalesTargetRules.validFrom(from)) {
                throw invalid("SALES_TARGET_SLAB_INVALID", SalesTargetRules.FROM_MESSAGE, "slabs[" + i + "].fromPercent");
            }
            if (!starts.add(from.stripTrailingZeros())) {
                throw invalid("SALES_TARGET_SLAB_INVALID", "Two slabs start at the same percent.", "slabs[" + i + "].fromPercent");
            }
            BigDecimal reward = SalesTargetRules.amount(asked.get(i).reward());
            if (!SalesTargetRules.validReward(type, reward)) {
                throw invalid("SALES_TARGET_SLAB_INVALID", type == IncentiveType.FIXED ? SalesTargetRules.AMOUNT_MESSAGE : SalesTargetRules.REWARD_PERCENT_MESSAGE,
                        "slabs[" + i + "].reward");
            }
            slabs.add(new Slab(from, reward));
        }
        slabs.sort(Comparator.comparing(Slab::fromPercent));
        return slabs;
    }

    /** The dates default to this calendar month in India. */
    private Filter filter(LocalDate fromDate, LocalDate toDate, String q) {
        LocalDate from = fromDate != null ? fromDate : (toDate == null ? today() : toDate).withDayOfMonth(1);
        LocalDate to = toDate != null ? toDate : from.withDayOfMonth(from.lengthOfMonth());
        if (from.isAfter(to)) {
            throw invalid("SALES_TARGET_RANGE_INVALID", "The From date must be on or before the To date.", "from");
        }
        if (days(from, to) > properties.maxDays()) {
            throw invalid("SALES_TARGET_RANGE_INVALID", "Choose a period of at most " + properties.maxDays() + " days.", "from");
        }
        String search = q == null || q.isBlank() ? null : q.trim();
        if (search != null && search.length() < MIN_SEARCH) {
            throw invalid("SALES_TARGET_SEARCH_TOO_SHORT", "Type at least " + MIN_SEARCH + " letters to search.", "q");
        }
        return new Filter(from, to, search == null ? "%" : SearchText.contains(search));
    }

    private static long days(LocalDate from, LocalDate to) {
        return ChronoUnit.DAYS.between(from, to) + 1;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private SalesTarget current(UUID tenantId, UUID id, long version) {
        SalesTarget target = targets.findForUpdate(tenantId, id).orElseThrow(SalesTargetService::missing);
        if (target.getVersion() != version) {
            throw conflict();
        }
        return target;
    }

    private static MarunthagamException missing() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_TARGET_NOT_FOUND", "This target doesn't exist.");
    }

    private SalesTargetResponse view(UUID tenantId, SalesTarget target) {
        return views(tenantId, List.of(target)).getFirst();
    }

    private List<SalesTargetResponse> views(UUID tenantId, List<SalesTarget> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, Achieved> sold = targets.findAchieved(tenantId, found.stream().map(SalesTarget::getId).toList()).stream()
                .collect(Collectors.toMap(Achieved::getId, Function.identity()));
        LocalDate today = today();
        return found.stream().map(t -> {
            Achieved a = sold.get(t.getId());
            BigDecimal achieved = t.getMeasure() == TargetMeasure.QTY ? a.getQty() : a.getValue();
            SalesTarget.Terms v = t.terms();
            TargetState state = v.from().isAfter(today) ? TargetState.UPCOMING : v.to().isBefore(today) ? TargetState.ENDED : TargetState.CURRENT;
            return mapper.toResponse(t, v, new TargetProgress(state, achieved, SalesTargetRules.percent(achieved, v.target()),
                    SalesTargetRules.reached(achieved, v.target()), a.getValue(), v.incentiveType() == null ? null
                            : SalesTargetRules.incentive(v.incentiveType(), v.slabs(), v.target(), achieved, a.getValue())));
        }).toList();
    }

    private static Map<String, Object> snapshot(SalesTarget t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("scope", t.getScope().name());
        m.put("for", t.getName());
        m.put("salesman", t.getSalesmanName());
        m.put("branch", t.getBranchName());
        m.put("measure", t.getMeasure().name());
        m.putAll(snapshot(t.terms()));
        return m;
    }

    private static Map<String, Object> snapshot(SalesTarget.Terms v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("target", two(v.target()));
        m.put("from", v.from().toString());
        m.put("to", v.to().toString());
        m.put("incentiveType", Objects.toString(v.incentiveType(), null));
        m.put("slabs", v.slabs().stream().map(s -> two(s.fromPercent()) + "% = " + two(s.reward())).toList());
        m.put("notes", v.notes());
        return m;
    }

    private static String two(BigDecimal v) {
        return SalesText.amount(v);
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        return new MarunthagamException(ErrorKind.INVALID, code, message).setProperty("field", field);
    }

    private static MarunthagamException duplicate() {
        return new MarunthagamException(ErrorKind.CONFLICT, "SALES_TARGET_DUPLICATE", "There is already a target for the same thing and the same dates. Change that one instead.");
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }
}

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

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup;
import com.setupsworks.marunthagam.modules.sales.domain.IncentiveType;
import com.setupsworks.marunthagam.modules.sales.domain.SalesTargetRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesTargetRules.Slab;
import com.setupsworks.marunthagam.modules.sales.domain.TargetMeasure;
import com.setupsworks.marunthagam.modules.sales.domain.TargetScope;
import com.setupsworks.marunthagam.modules.sales.repository.SalesTargetStore;
import com.setupsworks.marunthagam.modules.sales.repository.SalesTargetStore.Achieved;
import com.setupsworks.marunthagam.modules.sales.repository.SalesTargetStore.Filter;
import com.setupsworks.marunthagam.modules.sales.repository.SalesTargetStore.Row;
import com.setupsworks.marunthagam.modules.sales.repository.SalesTargetStore.Subject;
import com.setupsworks.marunthagam.modules.sales.repository.SalesTargetStore.Terms;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales targets and incentives (/wholesale/targets, WHS-22): a target for a salesman, an area, a company or a medicine
 * between two dates, how much of it is sold, what its slabs pay the salesman, and the salesmen ranked by achievement.
 * Reading needs {@code sales.target.view}, changing {@code sales.target.manage}. The incentive is a figure to pay from; it
 * posts nothing. What a target is about is fixed once saved; its number, dates, slabs and notes can change.
 */
@Service
public class SalesTargetService {

    @ConfigurationProperties("meno.sales.target")
    public record Properties(@DefaultValue("732") int maxDays) {
    }

    public static final String VIEW = "sales.target.view";
    public static final String MANAGE = "sales.target.manage";

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int MIN_SEARCH = 2;

    public enum TargetState {
        UPCOMING, CURRENT, ENDED
    }

    @Schema(name = "SalesTargetSlab")
    public record SlabView(String fromPercent, String reward) {
    }

    /** Money and packs are decimal text. {@code incentive} is null when the target pays none; before the last day it is the figure so far. */
    @Schema(name = "SalesTarget")
    public record View(UUID id, TargetScope scope, String name, UUID salesmanId, String salesmanName, UUID branchId, String branchName,
            TargetMeasure measure, String target, LocalDate from, LocalDate to, TargetState state, String achieved, String percent,
            boolean reached, String netSales, IncentiveType incentiveType, List<SlabView> slabs, String incentive, String notes, long version) {
    }

    @Schema(name = "SalesTargetPage")
    public record TargetPage(LocalDate from, LocalDate to, List<View> items, int page, int size, long totalItems, int totalPages) {
    }

    /** {@code averagePercent}: the plain average of the salesman's target percents. Equal averages share a rank. */
    @Schema(name = "SalesTargetLeader")
    public record Leader(int rank, UUID salesmanId, String name, int targets, int reached, String averagePercent, String incentive) {
    }

    @Schema(name = "SalesTargetLeaderboard")
    public record Leaderboard(LocalDate from, LocalDate to, List<Leader> items, String incentiveTotal) {
    }

    @Schema(name = "SalesTargetChoice")
    public record Choice(UUID id, String name) {
    }

    @Schema(name = "SalesTargetOptions")
    public record Options(List<Choice> salesmen, List<Choice> branches, List<String> areas) {
    }

    public record SubjectInput(TargetScope scope, UUID salesmanId, String area, UUID manufacturerId, UUID itemId, UUID branchId, TargetMeasure measure) {
    }

    public record SlabInput(String fromPercent, String reward) {
    }

    public record TermsInput(String target, LocalDate from, LocalDate to, IncentiveType incentiveType, List<SlabInput> slabs, String notes) {
    }

    private final SalesTargetStore store;
    private final SalesmanLookup salesmen;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    SalesTargetService(SalesTargetStore store, SalesmanLookup salesmen, CatalogFacade catalog, BranchDirectory branches, Properties properties,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.salesmen = salesmen;
        this.catalog = catalog;
        this.branches = branches;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TargetPage list(LocalDate from, LocalDate to, TargetScope scope, UUID salesmanId, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Filter f = filter(from, to, scope, salesmanId, q);
        long total = store.count(tenantId, f);
        List<View> items = views(tenantId, store.page(tenantId, f, (long) page * size, size));
        return new TargetPage(f.from(), f.to(), items, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public View get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return view(tenantId, find(tenantId, id));
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return new Options(salesmen.activeSalesmen(tenantId).stream().map(s -> new Choice(s.id(), s.name())).toList(),
                branches.branches(tenantId).stream().map(b -> new Choice(b.id(), b.name())).toList(), store.areas(tenantId));
    }

    /** Salesmen with a target touching the dates, best average first. Each target counts over its own whole period. */
    @Transactional(readOnly = true)
    public Leaderboard leaderboard(LocalDate from, LocalDate to) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Filter f = filter(from, to, null, null, null);
        Map<UUID, List<View>> bySalesman = new LinkedHashMap<>();
        views(tenantId, store.withSalesman(tenantId, f)).forEach(v -> bySalesman.computeIfAbsent(v.salesmanId(), k -> new ArrayList<>()).add(v));
        record Score(View first, int targets, int reached, BigDecimal average, BigDecimal incentive) {
        }
        List<Score> scores = new ArrayList<>(bySalesman.values().stream().map(vs -> {
            BigDecimal sum = vs.stream().map(v -> new BigDecimal(v.percent())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal pays = vs.stream().filter(v -> v.incentive() != null).map(v -> new BigDecimal(v.incentive())).reduce(BigDecimal.ZERO, BigDecimal::add);
            return new Score(vs.getFirst(), vs.size(), (int) vs.stream().filter(View::reached).count(),
                    sum.divide(BigDecimal.valueOf(vs.size()), 2, RoundingMode.DOWN), pays);
        }).toList());
        // Stable: salesmen on the same average stay in name order.
        scores.sort(Comparator.comparing(Score::average).reversed());
        List<Leader> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < scores.size(); i++) {
            Score s = scores.get(i);
            int rank = i > 0 && scores.get(i - 1).average().compareTo(s.average()) == 0 ? items.get(i - 1).rank() : i + 1;
            items.add(new Leader(rank, s.first().salesmanId(), s.first().salesmanName(), s.targets(), s.reached(), s.average().toPlainString(), two(s.incentive())));
            total = total.add(s.incentive());
        }
        return new Leaderboard(f.from(), f.to(), items, two(total));
    }

    @Transactional
    public View create(SubjectInput in, TermsInput input) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Subject subject = subject(tenantId, in);
        Terms terms = terms(subject, input);
        UUID id = Uuids.v7();
        try {
            store.insert(tenantId, id, subject, terms, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate();
        }
        Row saved = find(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_TARGET, id, "Set a sales target for " + saved.subjectName()).after(snapshot(saved)));
        return view(tenantId, saved);
    }

    @Transactional
    public View update(UUID id, String ifMatch, TermsInput input) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row before = current(tenantId, id, ifMatch);
        Terms terms = terms(before.subject(), input);
        if (snapshot(before.terms()).equals(snapshot(terms))) {
            return view(tenantId, before); // nothing changed: no new version, no audit entry
        }
        try {
            if (!store.update(tenantId, id, before.version(), before.subject().salesmanId(), terms, TenantContext.userId().orElse(null), clock.instant())) {
                throw conflict();
            }
        } catch (DuplicateKeyException e) {
            throw duplicate();
        }
        Row after = find(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_TARGET, id, "Changed the sales target for " + after.subjectName())
                .before(snapshot(before)).after(snapshot(after)));
        return view(tenantId, after);
    }

    @Transactional
    public void delete(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row before = current(tenantId, id, ifMatch);
        if (!store.delete(tenantId, id, before.version())) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.SALES_TARGET, id, "Removed the sales target for " + before.subjectName()).before(snapshot(before)));
    }

    // ---------------------------------------------------------------- rules

    private Subject subject(UUID tenantId, SubjectInput in) {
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
            area = store.areas(tenantId).stream().filter(a -> a.equalsIgnoreCase(asked)).findFirst()
                    .orElseThrow(() -> invalid("SALES_TARGET_AREA_INVALID", "Choose an area where you have customers.", "area"));
        }
        if (scope == TargetScope.COMPANY && (in.manufacturerId() == null || catalog.manufacturerName(in.manufacturerId()).isEmpty())) {
            throw invalid("SALES_TARGET_COMPANY_INVALID", "Choose a company.", "manufacturerId");
        }
        if (scope == TargetScope.PRODUCT && (in.itemId() == null || !catalog.findItem(in.itemId()).map(CatalogFacade.ItemRef::active).orElse(false))) {
            throw invalid("SALES_TARGET_ITEM_INVALID", "Choose an active medicine.", "itemId");
        }
        return new Subject(scope, in.salesmanId(), area, scope == TargetScope.COMPANY ? in.manufacturerId() : null,
                scope == TargetScope.PRODUCT ? in.itemId() : null, in.branchId(), in.measure());
    }

    private Terms terms(Subject subject, TermsInput in) {
        BigDecimal target = SalesTargetRules.amount(in.target());
        if (target == null) {
            throw invalid("SALES_TARGET_AMOUNT_INVALID", SalesTargetRules.AMOUNT_MESSAGE, "target");
        }
        if (in.to().isBefore(in.from())) {
            throw invalid("SALES_TARGET_DATES_INVALID", "The last day can't be before the first day.", "to");
        }
        if (days(in.from(), in.to()) > properties.maxDays()) {
            throw invalid("SALES_TARGET_DATES_INVALID", "A target can run for at most " + properties.maxDays() + " days.", "to");
        }
        String notes = in.notes() == null || in.notes().isBlank() ? null : in.notes().trim();
        return new Terms(target, in.from(), in.to(), in.incentiveType(), slabs(subject, in), notes);
    }

    private static List<Slab> slabs(Subject subject, TermsInput in) {
        List<SlabInput> asked = in.slabs() == null ? List.of() : in.slabs();
        IncentiveType type = in.incentiveType();
        if (type == null) {
            if (!asked.isEmpty()) {
                throw invalid("SALES_TARGET_INCENTIVE_INVALID", "Choose how the incentive is worked out.", "incentiveType");
            }
            return List.of();
        }
        if (subject.salesmanId() == null) {
            throw invalid("SALES_TARGET_INCENTIVE_INVALID", "An incentive needs a salesman to pay it to.", "incentiveType");
        }
        if (type == IncentiveType.PERCENT_BAND && subject.measure() == TargetMeasure.QTY) {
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
    private Filter filter(LocalDate fromDate, LocalDate toDate, TargetScope scope, UUID salesmanId, String q) {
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
        return new Filter(from, to, scope, salesmanId, search);
    }

    private static long days(LocalDate from, LocalDate to) {
        return ChronoUnit.DAYS.between(from, to) + 1;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private Row find(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_TARGET_NOT_FOUND", "This target doesn't exist."));
    }

    private Row current(UUID tenantId, UUID id, String ifMatch) {
        Row row = find(tenantId, id);
        if (Versions.fromIfMatch(ifMatch) != row.version()) {
            throw conflict();
        }
        return row;
    }

    private View view(UUID tenantId, Row row) {
        return views(tenantId, List.of(row)).getFirst();
    }

    private List<View> views(UUID tenantId, List<Row> rows) {
        Map<UUID, Achieved> sold = store.achieved(tenantId, rows.stream().map(Row::id).toList());
        LocalDate today = today();
        return rows.stream().map(r -> {
            Terms v = r.terms();
            Subject s = r.subject();
            Achieved a = sold.getOrDefault(r.id(), new Achieved(BigDecimal.ZERO, BigDecimal.ZERO));
            BigDecimal achieved = s.measure() == TargetMeasure.QTY ? a.qty() : a.value();
            TargetState state = v.from().isAfter(today) ? TargetState.UPCOMING : v.to().isBefore(today) ? TargetState.ENDED : TargetState.CURRENT;
            return new View(r.id(), s.scope(), r.subjectName(), s.salesmanId(), r.salesmanName(), s.branchId(), r.branchName(), s.measure(),
                    two(v.target()), v.from(), v.to(), state, two(achieved), SalesTargetRules.percent(achieved, v.target()).toPlainString(),
                    SalesTargetRules.reached(achieved, v.target()), two(a.value()), v.incentiveType(),
                    v.slabs().stream().map(x -> new SlabView(two(x.fromPercent()), two(x.reward()))).toList(),
                    v.incentiveType() == null ? null
                            : SalesTargetRules.incentive(v.incentiveType(), v.slabs(), v.target(), achieved, a.value()).toPlainString(),
                    v.notes(), r.version());
        }).toList();
    }

    private static Map<String, Object> snapshot(Row r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("scope", r.subject().scope().name());
        m.put("for", r.subjectName());
        m.put("salesman", r.salesmanName());
        m.put("branch", r.branchName());
        m.put("measure", r.subject().measure().name());
        m.putAll(snapshot(r.terms()));
        return m;
    }

    private static Map<String, Object> snapshot(Terms v) {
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
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }

    private static MarunthagamException duplicate() {
        return new MarunthagamException(HttpStatus.CONFLICT, "SALES_TARGET_DUPLICATE", "There is already a target for the same thing and the same dates. Change that one instead.");
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }
}

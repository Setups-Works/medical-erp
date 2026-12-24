package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.IdleStock;
import com.setupsworks.marunthagam.modules.party.api.CreditCustomers;
import com.setupsworks.marunthagam.modules.reporting.repository.IntelligenceStore;
import com.setupsworks.marunthagam.modules.reporting.repository.IntelligenceStore.Buyer;
import com.setupsworks.marunthagam.modules.reporting.repository.IntelligenceStore.Habit;
import com.setupsworks.marunthagam.modules.reporting.repository.IntelligenceStore.Sold;
import com.setupsworks.marunthagam.modules.reporting.repository.IntelligenceStore.Window;
import com.setupsworks.marunthagam.modules.reporting.service.IntelligenceRules.CustomerFlag;
import com.setupsworks.marunthagam.modules.reporting.service.IntelligenceRules.RefillState;
import com.setupsworks.marunthagam.modules.sales.api.CustomerPurchases;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer and product intelligence (/reports/intelligence, ANX-04, ANX-10): who may be leaving or is close to the credit limit, whose medicine is due again, and which medicines are dead, slow or
 * selling less; each opens its bills. Everything is limited to the branches the viewer works at. What a customer owes is account-wide, so credit flags need {@code party.outstanding.view} and every
 * branch, as on the customer history page. A customer's medicines are health data: the refill list and the customer's detail also need the customer and invoice permissions, and refills have no download.
 */
@Service
public class IntelligenceService {

    static final String VIEW = "reporting.intelligence.view";
    static final String EXPORT = "reporting.intelligence.export";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    /** {@code compareDays}: the length of "now" and "before"; {@code historyDays}: how far back a habit is read; {@code scanLimit}: idle stock rows read, the most valuable first. */
    @ConfigurationProperties("meno.reporting.intelligence")
    public record Properties(@DefaultValue("90") int compareDays, @DefaultValue("365") int historyDays, @DefaultValue("5000") int scanLimit, @DefaultValue("10") int detailRows) {
    }

    @Schema(name = "IntelligenceCustomer", description = "flags: OVER_LIMIT, NEAR_LIMIT, LAPSED, AT_RISK, DECLINING. usualGapDays: the middle number of days between bills. outstanding and creditLimit only for those who may see them.")
    public record CustomerRow(UUID id, String code, String name, List<String> flags, int visits, LocalDate lastBill, Long daysSince, Integer usualGapDays, String recent, String previous, String changePct,
            String outstanding, String creditLimit) {
    }

    /** The thresholds the flags were worked out with, for the screen to say so. */
    @Schema(name = "IntelligenceRulesUsed")
    public record Rules(int compareDays, int lapsedDays, int churnGapPct, int declinePct, int refillGracePct, String nearLimitPct) {
    }

    @Schema(name = "IntelligenceBranch")
    public record BranchChoice(UUID id, String name) {
    }

    @Schema(name = "IntelligenceCustomerPage", description = "counts per flag ignore the chosen flag. creditVisible false: the viewer may not see what customers owe, so there are no credit flags.")
    public record CustomerPage(List<CustomerRow> items, Map<String, Long> counts, Rules rules, List<BranchChoice> branches, boolean creditVisible, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "IntelligenceRefill", description = "state LATE, DUE, UPCOMING or STOPPED. expected: the last purchase plus the usual gap.")
    public record RefillRow(UUID customerId, String customerName, String phone, UUID itemId, String itemName, int purchases, LocalDate lastPurchase, int usualGapDays, LocalDate expected, String state) {
    }

    @Schema(name = "IntelligenceRefillPage")
    public record RefillPage(List<RefillRow> items, Map<String, Long> counts, Rules rules, List<BranchChoice> branches, int soonDays, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "IntelligenceMedicine", description = "flag DEAD, SLOW or DECLINING. recent and previous are units sold and only given for DECLINING.")
    public record MedicineRow(UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, String flag, String onHand, String value, LocalDate lastSale, String recent, String previous,
            String changePct) {
    }

    @Schema(name = "IntelligenceMedicinePage", description = "values: the landed cost on the shelf per flag.")
    public record MedicinePage(List<MedicineRow> items, Map<String, Long> counts, Map<String, String> values, Rules rules, List<BranchChoice> branches, boolean cutShort, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "IntelligenceBill")
    public record BillRow(UUID invoiceId, String docNo, LocalDate date, String branchName, String qty, String amount) {
    }

    @Schema(name = "IntelligenceSpend")
    public record SpendRow(UUID itemId, String itemName, String recent, String previous, LocalDate lastBought) {
    }

    @Schema(name = "IntelligenceCustomerDetail", description = "medicines: what they spent on each now and before, the biggest fall first.")
    public record CustomerDetail(UUID id, List<BillRow> bills, List<SpendRow> medicines, int compareDays) {
    }

    @Schema(name = "IntelligenceMonth")
    public record MonthRow(String month, String qty) {
    }

    @Schema(name = "IntelligenceMedicineDetail")
    public record MedicineDetail(UUID id, String name, List<MonthRow> months, List<BillRow> bills) {
    }

    private final IntelligenceStore store;
    private final CreditListService credit;
    private final CreditListProperties creditRules;
    private final IdleStock idle;
    private final CustomerPurchases purchases;
    private final CreditCustomers customers;
    private final CustomerHistoryProperties history;
    private final BranchDirectory branches;
    private final BranchAccess access;
    private final SettingsFacade settings;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;
    private final Properties properties;
    private final Clock clock;

    IntelligenceService(IntelligenceStore store, CreditListService credit, CreditListProperties creditRules, IdleStock idle, CustomerPurchases purchases, CreditCustomers customers,
            CustomerHistoryProperties history, BranchDirectory branches, BranchAccess access, SettingsFacade settings, ReportExporter exporter, PermissionChecker permissions, Properties properties,
            Clock clock) {
        this.store = store;
        this.credit = credit;
        this.creditRules = creditRules;
        this.idle = idle;
        this.purchases = purchases;
        this.customers = customers;
        this.history = history;
        this.branches = branches;
        this.access = access;
        this.settings = settings;
        this.exporter = exporter;
        this.permissions = permissions;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ customers

    @Transactional(readOnly = true)
    public CustomerPage customers(UUID branchId, String flag, String q, int page, int size) {
        permissions.require(VIEW);
        CustomerFlag wanted = one(CustomerFlag.class, flag);
        List<CustomerRow> all = customerRows(branchId, q);
        Map<String, Long> counts = counts(CustomerFlag.class, all, CustomerRow::flags);
        List<CustomerRow> shown = wanted == null ? all : all.stream().filter(r -> r.flags().contains(wanted.name())).toList();
        return new CustomerPage(cut(shown, page, size), counts, rules(), choices(), creditVisible(), page, size, shown.size(), pages(shown.size(), size));
    }

    public long exportCustomers(UUID branchId, String flag, String q, Sink sink) {
        permissions.require(VIEW);
        permissions.require(EXPORT);
        CustomerFlag wanted = one(CustomerFlag.class, flag);
        List<CustomerRow> rows = customerRows(branchId, q).stream().filter(r -> wanted == null || r.flags().contains(wanted.name())).toList();
        return export("customer-flags", "the customer flags", List.of("Code", "Customer", "Flags", "Days billed", "Last bill", "Days since", "Usual gap (days)", "Now", "Before", "Change %", "Outstanding", "Credit limit"),
                rows, r -> List.of(text(r.code()), r.name(), String.join(" ", r.flags()), String.valueOf(r.visits()), text(r.lastBill()), text(r.daysSince()), text(r.usualGapDays()), r.recent(), r.previous(),
                        text(r.changePct()), text(r.outstanding()), text(r.creditLimit())), branchId, flag, q, sink);
    }

    /** Only customers with a flag: credit first, then the most money at stake. */
    private List<CustomerRow> customerRows(UUID branchId, String q) {
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> scope = scope(tenantId, branchId);
        String search = search(q);
        Rules rules = rules();
        Window w = window();
        Map<UUID, CreditListService.Figures> owed = new HashMap<>();
        if (creditVisible()) {
            credit.allFigures(tenantId).forEach(f -> owed.put(f.customer().id(), f));
        }
        record Rated(CustomerRow row, BigDecimal weight) {
        }
        List<Rated> out = new ArrayList<>();
        for (Buyer b : store.buyers(tenantId, scope, w)) {
            CreditListService.Figures f = owed.remove(b.id());
            long since = ChronoUnit.DAYS.between(b.last(), w.today());
            List<CustomerFlag> flags = IntelligenceRules.flags(b.visits(), b.usualGap(), since, b.recent(), b.previous(), creditStatus(f), rules.lapsedDays(), rules.churnGapPct(), rules.declinePct());
            if (!flags.isEmpty() && matches(search, b.name(), b.code())) {
                out.add(new Rated(new CustomerRow(b.id(), b.code(), b.name(), names(flags), b.visits(), b.last(), since, b.usualGap(), money(b.recent()), money(b.previous()),
                        IntelligenceRules.changePct(b.recent(), b.previous()), owes(f), limit(f)), b.recent().add(b.previous())));
            }
        }
        // Close to the limit without a bill in the window: still a risk.
        for (CreditListService.Figures f : owed.values()) {
            List<CustomerFlag> flags = IntelligenceRules.flags(0, null, null, BigDecimal.ZERO, BigDecimal.ZERO, creditStatus(f), rules.lapsedDays(), rules.churnGapPct(), rules.declinePct());
            if (!flags.isEmpty() && matches(search, f.customer().name(), f.customer().code())) {
                out.add(new Rated(new CustomerRow(f.customer().id(), f.customer().code(), f.customer().name(), names(flags), 0, null, null, null, "0.00", "0.00", null, owes(f), limit(f)), f.outstanding()));
            }
        }
        return out.stream().sorted(Comparator.comparingInt((Rated r) -> CustomerFlag.valueOf(r.row().flags().getFirst()).ordinal()).thenComparing(Rated::weight, Comparator.reverseOrder())
                .thenComparing(r -> r.row().name(), String.CASE_INSENSITIVE_ORDER).thenComparing(r -> r.row().id())).map(Rated::row).toList();
    }

    /** OVERDUE hides whether the limit is close, so the limit is looked at on its own. */
    private CreditRules.Status creditStatus(CreditListService.Figures f) {
        return f == null ? null : CreditRules.status(f.customer().creditLimit(), f.outstanding(), BigDecimal.ZERO, creditRules.nearLimitPct());
    }

    private static String owes(CreditListService.Figures f) {
        return f == null ? null : money(f.outstanding());
    }

    private static String limit(CreditListService.Figures f) {
        return f == null || f.customer().creditLimit() == null ? null : money(f.customer().creditLimit());
    }

    @Transactional(readOnly = true)
    public CustomerDetail customer(UUID id, UUID branchId) {
        requirePeople();
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> scope = scope(tenantId, branchId);
        customers.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        return new CustomerDetail(id, purchases.bills(tenantId, id, scope, null, null, 0, properties.detailRows()).items().stream()
                .map(b -> new BillRow(b.id(), b.docNo(), b.docDate(), b.branchName(), null, money(b.total()))).toList(),
                store.spend(tenantId, scope, window(), id, properties.detailRows()).stream().map(s -> new SpendRow(s.itemId(), s.name(), money(s.recent()), money(s.previous()), s.last())).toList(),
                properties.compareDays());
    }

    // ------------------------------------------------------------------ refills

    @Transactional(readOnly = true)
    public RefillPage refills(UUID branchId, String state, String q, int soonDays, int page, int size) {
        requirePeople();
        RefillState wanted = one(RefillState.class, state);
        UUID tenantId = TenantContext.requireTenantId();
        Rules rules = rules();
        Window w = window();
        String search = search(q);
        List<RefillRow> all = new ArrayList<>();
        for (Habit h : store.habits(tenantId, scope(tenantId, branchId), w, history.refillMinPurchases())) {
            if (matches(search, h.partyName(), h.itemName())) {
                all.add(new RefillRow(h.partyId(), h.partyName(), h.phone(), h.itemId(), h.itemName(), h.purchases(), h.last(), h.usualGap(), h.last().plusDays(h.usualGap()),
                        IntelligenceRules.refill(h.last(), h.usualGap(), w.today(), rules.refillGracePct(), rules.churnGapPct(), soonDays).name()));
            }
        }
        all.sort(Comparator.comparingInt((RefillRow r) -> RefillState.valueOf(r.state()).ordinal()).thenComparing(RefillRow::expected).thenComparing(RefillRow::customerName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(RefillRow::itemName, String.CASE_INSENSITIVE_ORDER).thenComparing(RefillRow::customerId).thenComparing(RefillRow::itemId));
        List<RefillRow> shown = wanted == null ? all : all.stream().filter(r -> r.state().equals(wanted.name())).toList();
        return new RefillPage(cut(shown, page, size), counts(RefillState.class, all, r -> List.of(r.state())), rules, choices(), soonDays, page, size, shown.size(), pages(shown.size(), size));
    }

    // ------------------------------------------------------------------ medicines

    enum MedicineFlag { DEAD, DECLINING, SLOW }

    @Transactional(readOnly = true)
    public MedicinePage medicines(UUID branchId, String flag, String q, int page, int size) {
        permissions.require(VIEW);
        MedicineFlag wanted = one(MedicineFlag.class, flag);
        List<Medicine> all = medicineRows(branchId, q);
        Map<String, String> values = new LinkedHashMap<>();
        for (MedicineFlag f : MedicineFlag.values()) {
            values.put(f.name(), money(all.stream().filter(m -> m.row().flag().equals(f.name())).map(Medicine::value).reduce(BigDecimal.ZERO, BigDecimal::add)));
        }
        List<MedicineRow> shown = all.stream().map(Medicine::row).filter(r -> wanted == null || r.flag().equals(wanted.name())).toList();
        long idleRows = all.stream().filter(m -> !m.row().flag().equals(MedicineFlag.DECLINING.name())).count();
        return new MedicinePage(cut(shown, page, size), counts(MedicineFlag.class, all, m -> List.of(m.row().flag())), values, rules(), choices(), idleRows >= properties.scanLimit(), page, size, shown.size(),
                pages(shown.size(), size));
    }

    public long exportMedicines(UUID branchId, String flag, String q, Sink sink) {
        permissions.require(VIEW);
        permissions.require(EXPORT);
        MedicineFlag wanted = one(MedicineFlag.class, flag);
        List<MedicineRow> rows = medicineRows(branchId, q).stream().map(Medicine::row).filter(r -> wanted == null || r.flag().equals(wanted.name())).toList();
        return export("medicine-flags", "the medicine flags", List.of("Code", "Medicine", "Branch", "Flag", "On hand", "Value", "Last sale", "Units now", "Units before", "Change %"), rows,
                r -> List.of(text(r.itemCode()), r.itemName(), r.branchName(), r.flag(), r.onHand(), r.value(), text(r.lastSale()), text(r.recent()), text(r.previous()), text(r.changePct())), branchId, flag, q,
                sink);
    }

    private record Medicine(MedicineRow row, BigDecimal value) {
    }

    private record Place(UUID branchId, UUID itemId) {
    }

    /** Dead and slow come from the dead stock report's own rules. Declining: still on the shelf, not dead, and selling fewer units than before. */
    private List<Medicine> medicineRows(UUID branchId, String q) {
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> scope = scope(tenantId, branchId);
        String search = search(q);
        int declinePct = rules().declinePct();
        Map<Place, Medicine> found = new LinkedHashMap<>();
        for (IdleStock.Idle i : idle.idle(tenantId, scope, properties.scanLimit())) {
            found.put(new Place(i.branchId(), i.itemId()), new Medicine(new MedicineRow(i.branchId(), i.branchName(), i.itemId(), i.itemCode(), i.itemName(), i.classification(), plain(i.qty()), money(i.value()),
                    i.lastSale(), null, null, null), i.value()));
        }
        Map<Place, IdleStock.OnShelf> shelf = new HashMap<>();
        idle.onShelf(tenantId, scope).forEach(s -> shelf.put(new Place(s.branchId(), s.itemId()), s));
        for (Sold s : store.sold(tenantId, scope, window())) {
            Place at = new Place(s.branchId(), s.itemId());
            IdleStock.OnShelf now = shelf.get(at);
            Medicine other = found.get(at);
            // Falling sales say more than "slow", so they win over it; a medicine that has run out isn't a stock risk.
            if (now != null && (other == null || !MedicineFlag.DEAD.name().equals(other.row().flag())) && IntelligenceRules.declining(s.recent(), s.previous(), declinePct)) {
                found.put(at, new Medicine(new MedicineRow(s.branchId(), s.branchName(), s.itemId(), s.code(), s.name(), MedicineFlag.DECLINING.name(), plain(now.qty()), money(now.value()), s.last(),
                        plain(s.recent()), plain(s.previous()), IntelligenceRules.changePct(s.recent(), s.previous())), now.value()));
            }
        }
        return found.values().stream().filter(m -> matches(search, m.row().itemName(), m.row().itemCode())).sorted(Comparator.comparing(Medicine::value, Comparator.reverseOrder())
                .thenComparing(m -> m.row().itemName(), String.CASE_INSENSITIVE_ORDER).thenComparing(m -> m.row().itemId()).thenComparing(m -> m.row().branchId())).toList();
    }

    @Transactional(readOnly = true)
    public MedicineDetail medicine(UUID id, UUID branchId) {
        permissions.require(VIEW);
        permissions.require(CustomerHistoryService.INVOICE_VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> scope = scope(tenantId, branchId);
        String name = store.itemName(tenantId, id).stream().findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist."));
        Window w = window();
        return new MedicineDetail(id, name, store.itemMonths(tenantId, scope, id, w.start(), w.today()).stream().map(m -> new MonthRow(m.month(), plain(m.qty()))).toList(),
                store.itemBills(tenantId, scope, id, properties.detailRows()).stream().map(b -> new BillRow(b.invoiceId(), b.docNo(), b.date(), b.branchName(), plain(b.qty()), money(b.amount()))).toList());
    }

    // ------------------------------------------------------------------ helpers

    /** Which medicines a person buys is health data. */
    private void requirePeople() {
        permissions.require(VIEW);
        permissions.require(CustomerHistoryService.CUSTOMER_VIEW);
        permissions.require(CustomerHistoryService.INVOICE_VIEW);
    }

    private boolean creditVisible() {
        UUID tenantId = TenantContext.requireTenantId();
        return permissions.has(CreditListService.VIEW) && scope(tenantId, null).size() == branches.branches(tenantId).size();
    }

    private Rules rules() {
        return new Rules(properties.compareDays(), settings.number("reporting.lapsed_customer_days"), settings.number("reporting.churn_gap_percent"), settings.number("reporting.decline_percent"),
                settings.number("reporting.refill_grace_percent"), creditRules.nearLimitPct().stripTrailingZeros().toPlainString());
    }

    /** Far enough back that someone who lapsed is still found. */
    private Window window() {
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        LocalDate mid = today.minusDays(properties.compareDays() - 1L);
        return new Window(today.minusDays(Math.max(properties.historyDays(), 2L * settings.number("reporting.lapsed_customer_days"))), mid.minusDays(properties.compareDays()), mid, today);
    }

    /** The branches the viewer may narrow the page to. */
    private List<BranchChoice> choices() {
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> mine = scope(tenantId, null);
        return branches.branches(tenantId).stream().filter(b -> mine.contains(b.id())).map(b -> new BranchChoice(b.id(), b.name())).toList();
    }

    private List<UUID> scope(UUID tenantId, UUID branchId) {
        List<UUID> all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        List<UUID> mine = access.usable(tenantId, TenantContext.userId().orElse(null), all).stream().filter(all::contains).toList();
        if (branchId == null) {
            return mine;
        }
        if (!mine.contains(branchId)) {
            throw bad("REPORTING_BRANCH_UNKNOWN", "Choose one of your branches.");
        }
        return List.of(branchId);
    }

    private static <E extends Enum<E>> E one(Class<E> type, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw bad("REPORTING_FLAG_INVALID", "Choose one of the flags on the page.");
        }
    }

    private static <E extends Enum<E>, R> Map<String, Long> counts(Class<E> type, List<R> rows, Function<R, List<String>> flags) {
        Map<E, Long> n = new EnumMap<>(type);
        rows.forEach(r -> flags.apply(r).forEach(f -> n.merge(Enum.valueOf(type, f), 1L, Long::sum)));
        Map<String, Long> out = new LinkedHashMap<>();
        for (E e : type.getEnumConstants()) {
            out.put(e.name(), n.getOrDefault(e, 0L));
        }
        return out;
    }

    private static List<String> names(List<CustomerFlag> flags) {
        return flags.stream().map(Enum::name).toList();
    }

    private static String search(String q) {
        String s = q == null ? "" : q.strip().toLowerCase(Locale.ROOT);
        if (s.length() == 1) {
            throw bad("REPORTING_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        return s;
    }

    private static boolean matches(String search, String a, String b) {
        return search.isEmpty() || a.toLowerCase(Locale.ROOT).contains(search) || b != null && b.toLowerCase(Locale.ROOT).contains(search);
    }

    private static <R> List<R> cut(List<R> rows, int page, int size) {
        int start = (int) Math.min((long) page * size, rows.size());
        return rows.subList(start, Math.min(start + size, rows.size()));
    }

    private static int pages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }

    private <R> long export(String file, String what, List<String> header, List<R> rows, Function<R, List<String>> line, UUID branchId, String flag, String q, Sink sink) {
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("branchId", branchId);
        filters.put("flag", flag);
        filters.put("q", q == null || q.isBlank() ? null : q.strip());
        return exporter.export(new Export(EXPORT, file, what, header, rows::size, (offset, limit) -> rows.subList(Math.min(offset, rows.size()), Math.min(offset + limit, rows.size())).stream().map(line).toList(),
                filters), sink);
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static String text(Object v) {
        return v == null ? "" : v.toString();
    }

    private static String plain(BigDecimal v) {
        return v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}

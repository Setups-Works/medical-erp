package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.accounting.repository.FinalAccountsQueries;
import com.setupsworks.marunthagam.modules.accounting.repository.IncomeTaxStore;
import com.setupsworks.marunthagam.modules.accounting.repository.IncomeTaxStore.Books;
import com.setupsworks.marunthagam.modules.accounting.repository.IncomeTaxStore.PaymentRow;
import com.setupsworks.marunthagam.modules.accounting.repository.IncomeTaxStore.Plan;
import com.setupsworks.marunthagam.modules.accounting.repository.IncomeTaxStore.Taxpayer;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Line;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Payment;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Rule;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Income-tax overview for the owner (ACX-10, /dashboard/income-tax): the books' turnover and profit in a tax year next to the same days of
 * the year before, and what falls due by each advance-tax date out of the tax the person (or their accountant) estimates. Marunthagam does not
 * compute income tax: profit in the books is not taxable income. The taxpayer is the PAN; the books are those of the whole business.
 * Profit is worked out as in the final accounts (ACX-07): income less expenses plus the change in stock at landed cost.
 */
@Service
public class IncomeTaxService {

    static final String VIEW = "accounting.incometax.view";
    static final String MANAGE = "accounting.incometax.manage";
    static final String REGULAR = "REGULAR";
    static final String PRESUMPTIVE = "PRESUMPTIVE";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,14}(\\.\\d{1,2})?$");
    private static final Pattern CHALLAN = Pattern.compile("^[A-Za-z0-9/-]{1,40}$");

    @Schema(name = "IncomeTaxpayer")
    public record TaxpayerView(String pan, String names) {
    }

    @Schema(name = "IncomeTaxBooks", description = "turnover: sales before GST, less returns")
    public record BooksView(LocalDate from, LocalDate to, String turnover, String profit) {
    }

    @Schema(name = "AdvanceTaxEstimate")
    public record Estimate(String scheme, String estimatedTax, String taxDeducted, String payable, long version) {
    }

    @Schema(name = "AdvanceTaxInstalment", description = "target: to have paid in all by dueOn; toPay: what is missing from it now. Amounts and status only when there is an estimate that needs advance tax.")
    public record InstalmentView(LocalDate dueOn, String percent, String target, String toPay, @Schema(allowableValues = { "PAID", "PAID_LATE", "OVERDUE", "DUE" }) String status) {
    }

    @Schema(name = "AdvanceTaxPayment")
    public record PaymentView(UUID id, LocalDate paidOn, String amount, String challanNo) {
    }

    @Schema(name = "IncomeTaxOverview", description = "taxYear: the year it starts in. needed: null without an estimate, else whether advance tax is payable at all.")
    public record Overview(LocalDate today, List<TaxpayerView> taxpayers, String pan, int taxYear, int firstTaxYear, int currentTaxYear, LocalDate yearStart, LocalDate yearEnd, BooksView books, BooksView yearBefore, Estimate estimate, Boolean needed,
            String minimumTax, String law, List<InstalmentView> instalments, List<PaymentView> payments, String paid, boolean canManage) {
    }

    public record NewEstimate(String pan, Integer taxYear, String scheme, String estimatedTax, String taxDeducted) {
    }

    public record NewPayment(UUID id, String pan, Integer taxYear, LocalDate paidOn, String amount, String challanNo) {
    }

    private record Year(Rule rule, LocalDate start) {
        LocalDate end() {
            return start.plusYears(1).minusDays(1);
        }
    }

    private final IncomeTaxStore store;
    private final FinalAccountsQueries accounts;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    IncomeTaxService(IncomeTaxStore store, FinalAccountsQueries accounts, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.accounts = accounts;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Overview get(String pan, Integer taxYear) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<Taxpayer> people = store.taxpayers(tenantId);
        String who = pan == null && !people.isEmpty() ? people.getFirst().pan() : pan;
        if (who != null) {
            taxpayer(people, who);
        }
        return view(tenantId, people, who, year(taxYear));
    }

    /** Saves the estimate of a PAN's tax year. {@code ifMatch} is needed to change one that exists. */
    @Transactional
    public Overview saveEstimate(NewEstimate e, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        List<Taxpayer> people = store.taxpayers(tenantId);
        taxpayer(people, e.pan());
        Year year = year(e.taxYear());
        if (!REGULAR.equals(e.scheme()) && !PRESUMPTIVE.equals(e.scheme())) {
            throw bad("INCOME_TAX_SCHEME_INVALID", "Choose how the business pays tax.", "scheme");
        }
        BigDecimal estimate = amount(e.estimatedTax(), "estimatedTax");
        BigDecimal deducted = e.taxDeducted() == null || e.taxDeducted().isBlank() ? BigDecimal.ZERO : amount(e.taxDeducted(), "taxDeducted");
        Plan before = store.plan(tenantId, e.pan(), year.start().getYear()).orElse(null);
        Plan plan = new Plan(before == null ? IncomeTaxStore.newId() : before.id(), e.pan(), year.start().getYear(), e.scheme(), estimate, deducted, before == null ? 0 : Versions.fromIfMatch(ifMatch));
        boolean saved = before == null ? store.insertPlan(tenantId, plan, TenantContext.userId().orElse(null), clock.instant()) : store.updatePlan(tenantId, plan, TenantContext.userId().orElse(null), clock.instant());
        if (!saved) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INCOME_TAX_CHANGED", "Someone else changed this estimate. Reload the page and try again.");
        }
        AuditEvent event = AuditEvent.of(before == null ? AuditAction.CREATE : AuditAction.UPDATE, AuditEntity.ADVANCE_TAX, plan.id(), "Set the income tax estimate for the tax year " + label(year)).after(facts(plan));
        audit.record(before == null ? event : event.before(facts(before)));
        return view(tenantId, people, e.pan(), year);
    }

    /** Records tax paid to the government. The id is made by the client: the same payment sent twice is stored once. */
    @Transactional
    public Overview addPayment(NewPayment p) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        List<Taxpayer> people = store.taxpayers(tenantId);
        taxpayer(people, p.pan());
        Year year = year(p.taxYear());
        BigDecimal amount = amount(p.amount(), "amount");
        if (amount.signum() == 0) {
            throw bad("INCOME_TAX_AMOUNT_INVALID", "Enter an amount above 0.", "amount");
        }
        if (p.paidOn().isAfter(today())) {
            throw bad("INCOME_TAX_PAID_ON_INVALID", "The payment date can't be in the future.", "paidOn");
        }
        if (p.paidOn().isBefore(year.start()) || p.paidOn().isAfter(year.end())) {
            throw bad("INCOME_TAX_PAID_ON_INVALID", "Advance tax is paid within the tax year. Choose a date in " + label(year) + ".", "paidOn");
        }
        String challan = p.challanNo() == null || p.challanNo().isBlank() ? null : p.challanNo().strip();
        if (challan != null && !CHALLAN.matcher(challan).matches()) {
            throw bad("INCOME_TAX_CHALLAN_INVALID", "Use letters, digits, / and - only, up to 40.", "challanNo");
        }
        PaymentRow row = new PaymentRow(p.id(), p.pan(), year.start().getYear(), p.paidOn(), amount, challan);
        if (store.insertPayment(tenantId, row, TenantContext.userId().orElse(null), clock.instant())) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ADVANCE_TAX, row.id(), "Recorded advance tax paid for the tax year " + label(year)).after(facts(row)));
        } else if (store.payment(tenantId, p.id()).filter(x -> same(x, row)).isEmpty()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INCOME_TAX_PAYMENT_ID_USED", "This payment can't be saved under that id. Enter it again.");
        }
        return view(tenantId, people, p.pan(), year);
    }

    @Transactional
    public Overview removePayment(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        PaymentRow row = store.payment(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "INCOME_TAX_PAYMENT_NOT_FOUND", "This payment doesn't exist."));
        store.deletePayment(tenantId, id);
        Year year = year(row.taxYear());
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.ADVANCE_TAX, id, "Removed advance tax recorded for the tax year " + label(year)).before(facts(row)));
        return view(tenantId, store.taxpayers(tenantId), row.pan(), year);
    }

    /** What still has to be paid by the next date within {@code days}, per PAN with an estimate. For the reminder, so it checks no permission. */
    List<Upcoming> upcoming(UUID tenantId, LocalDate today, int days) {
        Year year = yearOf(today);
        return store.plans(tenantId, year.start().getYear()).stream().map(plan -> lines(tenantId, plan, year, today).stream()
                .filter(l -> !l.dueOn().isBefore(today) && l.toPay().signum() > 0).findFirst().filter(l -> !l.dueOn().isAfter(today.plusDays(days))).map(l -> new Upcoming(plan.id(), l.dueOn(), l.toPay())).orElse(null)).filter(Objects::nonNull).toList();
    }

    record Upcoming(UUID planId, LocalDate dueOn, BigDecimal toPay) {
    }

    // ------------------------------------------------------------------ helpers

    private Overview view(UUID tenantId, List<Taxpayer> people, String pan, Year year) {
        LocalDate today = today();
        int current = yearOf(today).start().getYear();
        LocalDate to = today.isBefore(year.end()) ? today : year.end();
        Plan plan = pan == null ? null : store.plan(tenantId, pan, year.start().getYear()).orElse(null);
        List<PaymentRow> payments = pan == null ? List.of() : store.payments(tenantId, pan, year.start().getYear());
        BigDecimal payable = plan == null ? null : AdvanceTaxSchedule.payable(plan.estimatedTax(), plan.taxDeducted());
        Boolean needed = plan == null ? null : AdvanceTaxSchedule.needed(payable, year.rule());
        List<InstalmentView> instalments = Boolean.TRUE.equals(needed)
                ? lines(tenantId, plan, year, today).stream().map(l -> new InstalmentView(l.dueOn(), percent(l.percent()), money(l.target()), money(l.toPay()), l.status().name())).toList()
                : store.instalments(year.rule().effectiveFrom(), plan == null ? REGULAR : plan.scheme()).stream().map(i -> new InstalmentView(AdvanceTaxSchedule.dueOn(year.start(), i), percent(i.cumulativePercent()), null, null, null)).toList();
        return new Overview(today, people.stream().map(p -> new TaxpayerView(p.pan(), p.names())).toList(), pan, year.start().getYear(), firstYear(), current, year.start(), year.end(),
                books(tenantId, year.start(), to), books(tenantId, year.start().minusYears(1), to.minusYears(1)),
                plan == null ? null : new Estimate(plan.scheme(), money(plan.estimatedTax()), money(plan.taxDeducted()), money(payable), plan.version()), needed, money(year.rule().minimumTax()), year.rule().law(), instalments,
                payments.stream().map(p -> new PaymentView(p.id(), p.paidOn(), money(p.amount()), p.challanNo())).toList(), money(payments.stream().map(PaymentRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add)), permissions.has(MANAGE));
    }

    private BooksView books(UUID tenantId, LocalDate from, LocalDate to) {
        Books b = store.books(tenantId, from, to);
        BigDecimal opening = accounts.stockValue(tenantId, from.atStartOfDay(ZONE).toInstant());
        BigDecimal closing = accounts.stockValue(tenantId, to.plusDays(1).atStartOfDay(ZONE).toInstant());
        return new BooksView(from, to, money(b.turnover()), money(b.result().add(closing).subtract(opening)));
    }

    private List<Line> lines(UUID tenantId, Plan plan, Year year, LocalDate today) {
        BigDecimal payable = AdvanceTaxSchedule.payable(plan.estimatedTax(), plan.taxDeducted());
        if (!AdvanceTaxSchedule.needed(payable, year.rule())) {
            return List.of();
        }
        List<Payment> paid = store.payments(tenantId, plan.pan(), plan.taxYear()).stream().map(p -> new Payment(p.paidOn(), p.amount())).toList();
        return AdvanceTaxSchedule.lines(year.start(), store.instalments(year.rule().effectiveFrom(), plan.scheme()), payable, paid, today);
    }

    private Year yearOf(LocalDate day) {
        Rule rule = store.rule(day).orElseThrow(IncomeTaxService::noYear);
        LocalDate start = AdvanceTaxSchedule.yearStart(day, rule.yearStartMonth());
        return new Year(store.rule(start).orElseThrow(IncomeTaxService::noYear), start);
    }

    private Year year(Integer taxYear) {
        Year current = yearOf(today());
        if (taxYear == null || taxYear == current.start().getYear()) {
            return current;
        }
        if (taxYear > current.start().getYear() || taxYear < firstYear()) {
            throw noYear();
        }
        LocalDate start = current.start().withYear(taxYear);
        return new Year(store.rule(start).orElseThrow(IncomeTaxService::noYear), start);
    }

    private int firstYear() {
        return store.firstRule().getYear();
    }

    private static void taxpayer(List<Taxpayer> people, String pan) {
        if (people.stream().noneMatch(p -> p.pan().equals(pan))) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INCOME_TAX_PAN_NOT_FOUND", "No firm of this business has that PAN.").setProperty("field", "pan");
        }
    }

    private static BigDecimal amount(String text, String field) {
        if (text == null || !MONEY.matcher(text.strip()).matches()) {
            throw bad("INCOME_TAX_AMOUNT_INVALID", "Enter an amount like 2500 or 2500.50.", field);
        }
        return new BigDecimal(text.strip());
    }

    private static boolean same(PaymentRow a, PaymentRow b) {
        return a.pan().equals(b.pan()) && a.taxYear() == b.taxYear() && a.paidOn().equals(b.paidOn()) && a.amount().compareTo(b.amount()) == 0 && Objects.equals(a.challanNo(), b.challanNo());
    }

    private static Map<String, Object> facts(Plan p) {
        return Map.of("taxYear", p.taxYear(), "scheme", p.scheme(), "estimatedTax", money(p.estimatedTax()), "taxDeducted", money(p.taxDeducted()));
    }

    private static Map<String, Object> facts(PaymentRow p) {
        Map<String, Object> out = new LinkedHashMap<>(Map.of("taxYear", p.taxYear(), "paidOn", p.paidOn().toString(), "amount", money(p.amount())));
        if (p.challanNo() != null) {
            out.put("challanNo", p.challanNo());
        }
        return out;
    }

    private static String label(Year y) {
        return y.start().getYear() + "-" + String.format("%02d", y.end().getYear() % 100);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String percent(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private static MarunthagamException noYear() {
        return bad("INCOME_TAX_YEAR_INVALID", "Choose a tax year from the list.", "taxYear");
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}

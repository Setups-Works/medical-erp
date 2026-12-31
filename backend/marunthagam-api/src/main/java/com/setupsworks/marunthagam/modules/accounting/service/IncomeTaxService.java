package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.LongSupplier;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.domain.AdvanceTaxInstalment;
import com.setupsworks.marunthagam.modules.accounting.domain.AdvanceTaxPayment;
import com.setupsworks.marunthagam.modules.accounting.domain.AdvanceTaxPlan;
import com.setupsworks.marunthagam.modules.accounting.dto.request.AdvanceTaxEstimateRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.AdvanceTaxPaymentRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.IncomeTaxOverviewResponse.Taxpayer;
import com.setupsworks.marunthagam.modules.accounting.dto.response.IncomeTaxOverviewResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.mapper.IncomeTaxMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.AdvanceTaxPaymentRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.AdvanceTaxPlanRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.AdvanceTaxRuleRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.StockValueRepository;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Instalment;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Line;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Payment;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Rule;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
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
    private static final String MANAGE = "accounting.incometax.manage";
    private static final String REGULAR = "REGULAR";
    private static final Set<String> SCHEMES = Set.of(REGULAR, "PRESUMPTIVE");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,14}(\\.\\d{1,2})?$");
    private static final Pattern CHALLAN = Pattern.compile("^[A-Za-z0-9/-]{1,40}$");

    /** A tax year and the rule it follows. */
    private record Year(Rule rule, LocalDate start) {

        int number() {
            return start.getYear();
        }

        LocalDate end() {
            return start.plusYears(1).minusDays(1);
        }

        String label() {
            return number() + "-" + String.format("%02d", end().getYear() % 100);
        }
    }

    /** What the reminder says: the part of an estimate still to be paid by a date. */
    record Upcoming(UUID planId, LocalDate dueOn, BigDecimal toPay) {
    }

    private final AdvanceTaxRuleRepository rules;
    private final AdvanceTaxPlanRepository plans;
    private final AdvanceTaxPaymentRepository payments;
    private final LedgerMovements ledgers;
    private final StockValueRepository stock;
    private final CompanyDirectory companies;
    private final IncomeTaxMapper mapper;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    IncomeTaxService(AdvanceTaxRuleRepository rules, AdvanceTaxPlanRepository plans,
            AdvanceTaxPaymentRepository payments, LedgerMovements ledgers, StockValueRepository stock,
            CompanyDirectory companies, IncomeTaxMapper mapper, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.rules = rules;
        this.plans = plans;
        this.payments = payments;
        this.ledgers = ledgers;
        this.stock = stock;
        this.companies = companies;
        this.mapper = mapper;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public IncomeTaxOverviewResponse get(String pan, Integer taxYear) {
        UUID tenantId = TenantContext.requireTenantId();
        List<Taxpayer> people = taxpayers();
        String who = pan == null && !people.isEmpty() ? people.getFirst().pan() : pan;
        if (who != null) {
            requireTaxpayer(people, who);
        }
        return overview(tenantId, people, who, year(taxYear));
    }

    /**
     * Saves the estimate of a PAN's tax year.
     *
     * @param version the version seen; asked for only to change an estimate that exists
     */
    @Transactional
    public IncomeTaxOverviewResponse saveEstimate(AdvanceTaxEstimateRequest r, LongSupplier version) {
        UUID tenantId = TenantContext.requireTenantId();
        List<Taxpayer> people = taxpayers();
        requireTaxpayer(people, r.pan());
        Year year = year(r.taxYear());
        if (!SCHEMES.contains(r.scheme())) {
            throw invalid("INCOME_TAX_SCHEME_INVALID", "Choose how the business pays tax.", "scheme");
        }
        BigDecimal estimate = amount(r.estimatedTax(), "estimatedTax");
        BigDecimal deducted = r.taxDeducted() == null || r.taxDeducted().isBlank() ? BigDecimal.ZERO
                : amount(r.taxDeducted(), "taxDeducted");
        Optional<AdvanceTaxPlan> before = plans.findForUpdate(tenantId, r.pan(), year.number());
        if (before.isPresent()) {
            change(before.get(), r.scheme(), estimate, deducted, version.getAsLong(), year);
        } else {
            add(tenantId, r.pan(), year, r.scheme(), estimate, deducted);
        }
        return overview(tenantId, people, r.pan(), year);
    }

    private void add(UUID tenantId, String pan, Year year, String scheme, BigDecimal estimate, BigDecimal deducted) {
        AdvanceTaxPlan plan = new AdvanceTaxPlan(tenantId, pan, year.number(), scheme, estimate, deducted,
                TenantContext.userId().orElse(null), clock.instant());
        try {
            plans.saveAndFlush(plan);
        } catch (DataIntegrityViolationException e) {
            throw changed();
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ADVANCE_TAX, plan.getId(),
                "Set the income tax estimate for the tax year " + year.label()).after(facts(plan)));
    }

    private void change(AdvanceTaxPlan plan, String scheme, BigDecimal estimate, BigDecimal deducted, long version,
            Year year) {
        if (plan.getVersion() != version) {
            throw changed();
        }
        Map<String, Object> before = facts(plan);
        plan.estimate(scheme, estimate, deducted, TenantContext.userId().orElse(null), clock.instant());
        plans.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ADVANCE_TAX, plan.getId(),
                "Set the income tax estimate for the tax year " + year.label()).before(before).after(facts(plan)));
    }

    /** Records tax paid to the government. The id is made by the client: the same payment sent twice is stored once. */
    @Transactional
    public IncomeTaxOverviewResponse addPayment(AdvanceTaxPaymentRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        List<Taxpayer> people = taxpayers();
        requireTaxpayer(people, r.pan());
        Year year = year(r.taxYear());
        BigDecimal amount = amount(r.amount(), "amount");
        if (amount.signum() == 0) {
            throw invalid("INCOME_TAX_AMOUNT_INVALID", "Enter an amount above 0.", "amount");
        }
        if (r.paidOn().isAfter(today())) {
            throw invalid("INCOME_TAX_PAID_ON_INVALID", "The payment date can't be in the future.", "paidOn");
        }
        if (r.paidOn().isBefore(year.start()) || r.paidOn().isAfter(year.end())) {
            throw invalid("INCOME_TAX_PAID_ON_INVALID",
                    "Advance tax is paid within the tax year. Choose a date in " + year.label() + ".", "paidOn");
        }
        String challan = r.challanNo() == null || r.challanNo().isBlank() ? null : r.challanNo().strip();
        if (challan != null && !CHALLAN.matcher(challan).matches()) {
            throw invalid("INCOME_TAX_CHALLAN_INVALID", "Use letters, digits, / and - only, up to 40.", "challanNo");
        }
        AdvanceTaxPayment payment = new AdvanceTaxPayment(r.id(), tenantId, r.pan(), year.number(), r.paidOn(), amount,
                challan, TenantContext.userId().orElse(null), clock.instant());
        Optional<AdvanceTaxPayment> earlier = payments.findByTenantIdAndId(tenantId, r.id());
        if (earlier.isEmpty()) {
            record(payment, year);
        } else if (!earlier.get().sameAs(payment)) {
            throw idUsed();
        }
        return overview(tenantId, people, r.pan(), year);
    }

    private void record(AdvanceTaxPayment payment, Year year) {
        try {
            payments.saveAndFlush(payment);
        } catch (DataIntegrityViolationException e) {
            throw idUsed();
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ADVANCE_TAX, payment.getId(),
                "Recorded advance tax paid for the tax year " + year.label()).after(facts(payment)));
    }

    @Transactional
    public IncomeTaxOverviewResponse removePayment(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        AdvanceTaxPayment payment = payments.findByTenantIdAndId(tenantId, id).orElseThrow(() ->
                AccountingErrors.notFound("INCOME_TAX_PAYMENT_NOT_FOUND", "This payment doesn't exist."));
        payments.delete(payment);
        payments.flush();
        Year year = year(payment.getTaxYear());
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.ADVANCE_TAX, id,
                "Removed advance tax recorded for the tax year " + year.label()).before(facts(payment)));
        return overview(tenantId, taxpayers(), payment.getPan(), year);
    }

    /** What still has to be paid by the next date within {@code days}, per PAN with an estimate, for the reminder. */
    List<Upcoming> upcoming(UUID tenantId, LocalDate today, int days) {
        Year year = yearOf(today);
        return plans.findByTenantIdAndTaxYearOrderByPanAsc(tenantId, year.number()).stream()
                .flatMap(plan -> next(plan, year, today).filter(l -> !l.dueOn().isAfter(today.plusDays(days)))
                        .map(l -> new Upcoming(plan.getId(), l.dueOn(), l.toPay())).stream())
                .toList();
    }

    private Optional<Line> next(AdvanceTaxPlan plan, Year year, LocalDate today) {
        BigDecimal payable = payable(plan);
        if (!AdvanceTaxSchedule.needed(payable, year.rule())) {
            return Optional.empty();
        }
        return lines(plan, payable, paid(plan.getTenantId(), plan.getPan(), year), year, today).stream()
                .filter(l -> !l.dueOn().isBefore(today) && l.toPay().signum() > 0).findFirst();
    }

    // ------------------------------------------------------------------ helpers

    private IncomeTaxOverviewResponse overview(UUID tenantId, List<Taxpayer> people, String pan, Year year) {
        LocalDate today = today();
        LocalDate to = today.isBefore(year.end()) ? today : year.end();
        AdvanceTaxPlan plan = pan == null ? null
                : plans.findByTenantIdAndPanAndTaxYear(tenantId, pan, year.number()).orElse(null);
        List<AdvanceTaxPayment> paid = pan == null ? List.of() : paid(tenantId, pan, year);
        BigDecimal payable = plan == null ? null : payable(plan);
        Boolean needed = plan == null ? null : AdvanceTaxSchedule.needed(payable, year.rule());
        List<IncomeTaxOverviewResponse.Instalment> instalments = Boolean.TRUE.equals(needed)
                ? lines(plan, payable, paid, year, today).stream().map(mapper::toInstalment).toList()
                : dates(year, plan == null ? REGULAR : plan.getScheme());
        return new IncomeTaxOverviewResponse(today, people, pan, year.number(), firstYear(), yearOf(today).number(),
                year.start(), year.end(), books(tenantId, year.start(), to),
                books(tenantId, year.start().minusYears(1), to.minusYears(1)),
                plan == null ? null : mapper.toEstimate(plan, payable), needed,
                AmountText.two(year.rule().minimumTax()), year.rule().law(), instalments,
                paid.stream().map(mapper::toPayment).toList(),
                AmountText.two(Decimals.sum(paid.stream().map(AdvanceTaxPayment::getAmount).toList())),
                permissions.has(MANAGE));
    }

    private List<IncomeTaxOverviewResponse.Instalment> dates(Year year, String scheme) {
        return rules.findInstalments(year.rule().effectiveFrom(), scheme).stream()
                .map(i -> mapper.toInstalment(i, AdvanceTaxSchedule.dueOn(year.start(), instalment(i)))).toList();
    }

    private IncomeTaxOverviewResponse.Books books(UUID tenantId, LocalDate from, LocalDate to) {
        LedgerMovements.Result result = ledgers.result(tenantId, from, to);
        BigDecimal opening = stock.valueBefore(tenantId, from.atStartOfDay(ZONE).toInstant());
        BigDecimal closing = stock.valueBefore(tenantId, to.plusDays(1).atStartOfDay(ZONE).toInstant());
        return new IncomeTaxOverviewResponse.Books(from, to, AmountText.two(result.turnover()),
                AmountText.two(result.income().add(closing).subtract(opening)));
    }

    private List<AdvanceTaxPayment> paid(UUID tenantId, String pan, Year year) {
        return payments.findByTenantIdAndPanAndTaxYearOrderByPaidOnAscCreatedAtAsc(tenantId, pan, year.number());
    }

    private static BigDecimal payable(AdvanceTaxPlan plan) {
        return AdvanceTaxSchedule.payable(plan.getEstimatedTax(), plan.getTaxDeducted());
    }

    private List<Line> lines(AdvanceTaxPlan plan, BigDecimal payable, List<AdvanceTaxPayment> paid, Year year,
            LocalDate today) {
        return AdvanceTaxSchedule.lines(year.start(),
                rules.findInstalments(year.rule().effectiveFrom(), plan.getScheme()).stream()
                        .map(IncomeTaxService::instalment).toList(),
                payable, paid.stream().map(p -> new Payment(p.getPaidOn(), p.getAmount())).toList(), today);
    }

    private static Instalment instalment(AdvanceTaxInstalment i) {
        return new Instalment(i.getKey().seq(), i.getDueMonth(), i.getDueDay(), i.getCumulativePercent());
    }

    private Rule rule(LocalDate day) {
        return rules.findFirstByEffectiveFromLessThanEqualOrderByEffectiveFromDesc(day)
                .map(r -> new Rule(r.getEffectiveFrom(), r.getYearStartMonth(), r.getMinimumTax(), r.getLaw()))
                .orElseThrow(IncomeTaxService::noYear);
    }

    private Year yearOf(LocalDate day) {
        LocalDate start = AdvanceTaxSchedule.yearStart(day, rule(day).yearStartMonth());
        return new Year(rule(start), start);
    }

    private Year year(Integer taxYear) {
        Year current = yearOf(today());
        if (taxYear == null || taxYear == current.number()) {
            return current;
        }
        if (taxYear > current.number() || taxYear < firstYear()) {
            throw noYear();
        }
        LocalDate start = current.start().withYear(taxYear);
        return new Year(rule(start), start);
    }

    /** The first tax year there is a rule for. */
    private int firstYear() {
        return rules.findFirstDate().getYear();
    }

    /** One per PAN, the main company's first: several firms of one owner may share it. */
    private List<Taxpayer> taxpayers() {
        Map<String, String> names = new LinkedHashMap<>();
        companies.registrations().stream().filter(c -> c.pan() != null).forEach(c -> names.merge(c.pan(),
                c.tradeName() == null ? c.legalName() : c.tradeName(), (a, b) -> a + ", " + b));
        return names.entrySet().stream().map(e -> new Taxpayer(e.getKey(), e.getValue())).toList();
    }

    private static void requireTaxpayer(List<Taxpayer> people, String pan) {
        if (people.stream().noneMatch(p -> p.pan().equals(pan))) {
            throw AccountingErrors.notFound("INCOME_TAX_PAN_NOT_FOUND", "No firm of this business has that PAN.")
                    .setProperty("field", "pan");
        }
    }

    private static BigDecimal amount(String text, String field) {
        if (text == null || !MONEY.matcher(text.strip()).matches()) {
            throw invalid("INCOME_TAX_AMOUNT_INVALID", "Enter an amount like 2500 or 2500.50.", field);
        }
        return new BigDecimal(text.strip());
    }

    private static Map<String, Object> facts(AdvanceTaxPlan p) {
        return Map.of("taxYear", p.getTaxYear(), "scheme", p.getScheme(), "estimatedTax",
                AmountText.two(p.getEstimatedTax()), "taxDeducted", AmountText.two(p.getTaxDeducted()));
    }

    private static Map<String, Object> facts(AdvanceTaxPayment p) {
        Map<String, Object> out = new LinkedHashMap<>(Map.of("taxYear", p.getTaxYear(), "paidOn",
                p.getPaidOn().toString(), "amount", AmountText.two(p.getAmount())));
        if (p.getChallanNo() != null) {
            out.put("challanNo", p.getChallanNo());
        }
        return out;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static MarunthagamException changed() {
        return AccountingErrors.conflict("INCOME_TAX_CHANGED",
                "Someone else changed this estimate. Reload the page and try again.");
    }

    private static MarunthagamException idUsed() {
        return AccountingErrors.conflict("INCOME_TAX_PAYMENT_ID_USED",
                "This payment can't be saved under that id. Enter it again.");
    }

    private static MarunthagamException noYear() {
        return invalid("INCOME_TAX_YEAR_INVALID", "Choose a tax year from the list.", "taxYear");
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        return AccountingErrors.invalid(code, message, field);
    }
}

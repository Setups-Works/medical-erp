package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.api.Tds;
import com.setupsworks.marunthagam.modules.accounting.domain.CommissionVoucher;
import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;
import com.setupsworks.marunthagam.modules.accounting.dto.request.CommissionVoucherRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CommissionListResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CommissionVoucherResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.CommissionMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.CommissionVoucherRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.service.VoucherBook.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.api.CommissionFigures;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Commission vouchers (RPT-21). A posted voucher is never edited; cancelling posts the reversal. */
@Service
public class CommissionVoucherService {

    private static final String SOURCE = "COMMISSION";
    private static final String SALESMAN = "SALESMAN";
    private static final String PURCHASE = "PURCHASE";
    private static final Limit LISTED = Limit.of(200);
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Who is paid, on what, and how much; {@code payeeId} is null for a name only. */
    private record Earned(UUID payeeId, String name, BigDecimal base, BigDecimal percent, BigDecimal commission) {
    }

    private final CommissionVoucherRepository commissions;
    private final LedgerAccountRepository locks;
    private final VoucherBook vouchers;
    private final CommissionFigures figures;
    private final SettingsFacade settings;
    private final CommissionMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    CommissionVoucherService(CommissionVoucherRepository commissions, LedgerAccountRepository locks,
            VoucherBook vouchers, CommissionFigures figures, SettingsFacade settings, CommissionMapper mapper,
            AuditRecorder audit, Clock clock) {
        this.commissions = commissions;
        this.locks = locks;
        this.vouchers = vouchers;
        this.figures = figures;
        this.settings = settings;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    /** The latest vouchers, and everyone who earns commission. */
    @Transactional(readOnly = true)
    public CommissionListResponse list() {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        List<CommissionListResponse.Payee> payees = new ArrayList<>();
        for (CommissionFigures.Payee type : CommissionFigures.Payee.values()) {
            figures.lines(tenantId, type, null, null, today, today).stream()
                    .filter(line -> line.active() && earns(line)).map(line -> mapper.toPayee(line, type))
                    .forEach(payees::add);
        }
        return new CommissionListResponse(commissions.findByTenantIdOrderByNumberDesc(tenantId, LISTED).stream()
                .map(mapper::toResponse).toList(), payees);
    }

    private static boolean earns(CommissionFigures.Line line) {
        return positive(line.masterPercent()) || line.customers().stream().anyMatch(c -> positive(c.percent()));
    }

    private static boolean positive(BigDecimal v) {
        return v != null && v.signum() > 0;
    }

    @Transactional
    public CommissionVoucherResponse post(CommissionVoucherRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        lock(tenantId);
        Optional<CommissionVoucher> replay = commissions.findByTenantIdAndId(tenantId, r.id());
        if (replay.isPresent()) {
            return mapper.toResponse(replay.get());
        }
        LocalDate date = r.date() == null ? today() : r.date();
        if (r.from().isAfter(r.to()) || r.to().isAfter(date) || date.isAfter(today())) {
            throw invalid("Choose a period that has ended, and a voucher date from its last day up to today.");
        }
        String side = r.side() == null ? "SALES" : r.side();
        if (PURCHASE.equals(side) && SALESMAN.equals(r.payeeType())) {
            throw invalid("Commission on purchases is paid to an agent.");
        }
        Earned earned = earned(tenantId, r, side);
        if (earned.name().isEmpty() || !positive(earned.base()) || !positive(earned.percent())
                || earned.percent().compareTo(HUNDRED) > 0) {
            throw invalid("There is no commission to post: enter a name, an amount above zero and a percent.");
        }
        if (!positive(earned.commission())) {
            throw invalid("The commission works out to nothing.");
        }
        if (commissions.overlaps(tenantId, r.payeeType(), earned.name(), earned.payeeId(), side, r.from(), r.to())) {
            throw AccountingErrors.conflict("ACCOUNTING_COMMISSION_OVERLAP",
                    "A voucher already covers part of this period for them.");
        }
        return mapper.toResponse(save(tenantId, r, side, date, earned));
    }

    private CommissionVoucher save(UUID tenantId, CommissionVoucherRequest r, String side, LocalDate date,
            Earned earned) {
        BigDecimal rate = BigDecimal.valueOf(settings.number("reporting.commission_tds_basis_points"))
                .movePointLeft(2);
        BigDecimal tds = tds(tenantId, r.payeeType(), earned, date, rate);
        boolean salesman = SALESMAN.equals(r.payeeType());
        int number = commissions.findLastNumber(tenantId).orElse(0) + 1;
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        CommissionVoucher voucher = commissions.saveAndFlush(new CommissionVoucher(r.id(), tenantId, number,
                r.payeeType(), salesman ? earned.payeeId() : null, salesman ? null : earned.payeeId(), earned.name(),
                date, r.from(), r.to(), side, earned.base(), earned.percent(), earned.commission(),
                tds.signum() == 0 ? BigDecimal.ZERO : rate, tds, by, now));
        List<Entry> entries = new ArrayList<>();
        entries.add(entry(tenantId, PURCHASE.equals(side) ? "COMMISSION_PURCHASE" : "COMMISSION_EXPENSE", "DR",
                voucher.getCommission()));
        entries.add(entry(tenantId, "COMMISSION_PAYABLE", "CR", voucher.getPayable()));
        if (tds.signum() > 0) {
            entries.add(entry(tenantId, "TDS_PAYABLE", "CR", tds));
        }
        vouchers.insert(tenantId, null, SOURCE, date, SOURCE, r.id(), "Commission " + number + " to " + earned.name(),
                entries, by, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COMMISSION_VOUCHER, r.id().toString(),
                "Posted commission voucher " + number));
        return voucher;
    }

    /** TDS once the payee's commission of the April to March year is above the threshold. */
    private BigDecimal tds(UUID tenantId, String payeeType, Earned earned, LocalDate date, BigDecimal rate) {
        if (rate.signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal before = Decimals.orZero(commissions.sumSince(tenantId, payeeType, earned.name(), earned.payeeId(),
                IndianYear.startOf(date)));
        return Tds.compute(before, earned.commission(),
                BigDecimal.valueOf(settings.number("reporting.commission_tds_threshold")), rate).tds();
    }

    private Earned earned(UUID tenantId, CommissionVoucherRequest r, String side) {
        boolean salesman = SALESMAN.equals(r.payeeType());
        UUID payeeId = salesman ? r.salesmanId() : r.agentId();
        if (!salesman && payeeId == null) {
            String name = r.agentName() == null ? "" : r.agentName().trim();
            return new Earned(null, name, r.baseAmount(), r.percent(), percentOf(r.baseAmount(), r.percent()));
        }
        CommissionFigures.Payee type = salesman ? CommissionFigures.Payee.SALESMAN : CommissionFigures.Payee.AGENT;
        CommissionFigures.Line line = Optional.ofNullable(payeeId).flatMap(id ->
                figures.lines(tenantId, type, id, null, r.from(), r.to()).stream().findFirst()).orElseThrow(() ->
                invalid(salesman ? "Choose a salesman." : "Choose an agent."));
        if (PURCHASE.equals(side)) {
            // Purchases are not assigned to agents, so the amount is typed; the percent defaults to the master's.
            BigDecimal percent = r.percent() == null ? line.masterPercent() : r.percent();
            return new Earned(payeeId, line.name(), r.baseAmount(), percent, percentOf(r.baseAmount(), percent));
        }
        return new Earned(payeeId, line.name(), line.netSales(), appliedPercent(line), line.commission());
    }

    private static BigDecimal percentOf(BigDecimal base, BigDecimal percent) {
        return base == null || percent == null ? null : base.multiply(percent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /** The one percent used, else (customers on different percents) what the commission is of the base. */
    private static BigDecimal appliedPercent(CommissionFigures.Line line) {
        List<BigDecimal> used = line.customers().stream()
                .filter(c -> c.netSales().signum() != 0 && c.percent() != null)
                .map(c -> c.percent().setScale(2, RoundingMode.HALF_UP)).distinct().toList();
        boolean allHaveOne = line.customers().stream().allMatch(c -> c.netSales().signum() == 0 || c.percent() != null);
        if (used.size() == 1 && allHaveOne) {
            return used.getFirst();
        }
        return line.netSales().signum() == 0 ? BigDecimal.ZERO
                : line.commission().multiply(HUNDRED).divide(line.netSales(), 2, RoundingMode.HALF_UP);
    }

    @Transactional
    public CommissionVoucherResponse cancel(UUID id, String reason) {
        UUID tenantId = TenantContext.requireTenantId();
        lock(tenantId);
        CommissionVoucher voucher = commissions.findByTenantIdAndId(tenantId, id).orElseThrow(() ->
                AccountingErrors.notFound("ACCOUNTING_COMMISSION_NOT_FOUND", "We couldn’t find that voucher."));
        if (voucher.isCancelled()) {
            return mapper.toResponse(voucher);
        }
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        voucher.cancel(reason.trim(), by, now);
        commissions.flush();
        vouchers.insert(tenantId, null, SOURCE + Voucher.REVERSAL, today(), SOURCE, id,
                "Reversal of commission " + voucher.getNumber(),
                vouchers.mirror(tenantId, SOURCE, id, SOURCE).orElseThrow(), by, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COMMISSION_VOUCHER, id.toString(),
                "Cancelled commission voucher " + voucher.getNumber()));
        return mapper.toResponse(voucher);
    }

    /** One poster at a time per business: the number, the overlap check and the TDS total depend on it. */
    private void lock(UUID tenantId) {
        locks.lock("commission:" + tenantId);
    }

    private Entry entry(UUID tenantId, String code, String side, BigDecimal amount) {
        return new Entry(vouchers.systemLedger(tenantId, code, TenantContext.userId().orElse(null), clock.instant()),
                side, amount);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static MarunthagamException invalid(String message) {
        return AccountingErrors.invalid("ACCOUNTING_COMMISSION_INVALID", message);
    }
}

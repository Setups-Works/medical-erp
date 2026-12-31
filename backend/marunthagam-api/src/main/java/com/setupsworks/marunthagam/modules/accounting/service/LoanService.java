package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.domain.Loan;
import com.setupsworks.marunthagam.modules.accounting.domain.LoanInstalment;
import com.setupsworks.marunthagam.modules.accounting.domain.LoanSchedule;
import com.setupsworks.marunthagam.modules.accounting.dto.request.LoanRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LoanResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.FinanceRegisterMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.LoanInstalmentRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LoanRepository;
import com.setupsworks.marunthagam.modules.accounting.service.VoucherBook.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Loans taken, their monthly reducing-balance instalments and interest booking (ACX-05). */
@Service
public class LoanService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int LENDER_MAX = 120;
    private static final int MONTHS_MAX = 360;
    private static final BigDecimal RATE_MAX = BigDecimal.valueOf(100);

    private final LoanRepository loans;
    private final LoanInstalmentRepository instalments;
    private final RegisterPoster books;
    private final FinanceRegisterMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    LoanService(LoanRepository loans, LoanInstalmentRepository instalments, RegisterPoster books,
            FinanceRegisterMapper mapper, AuditRecorder audit, Clock clock) {
        this.loans = loans;
        this.instalments = instalments;
        this.books = books;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<LoanResponse> list() {
        return all(TenantContext.requireTenantId());
    }

    private List<LoanResponse> all(UUID tenantId) {
        Map<UUID, List<LoanInstalment>> paid = instalments.findByTenantId(tenantId).stream()
                .collect(Collectors.groupingBy(LoanInstalment::getLoanId));
        return loans.findByTenantIdOrderByLoanDateDescLenderAsc(tenantId).stream()
                .map(l -> response(l, paid.getOrDefault(l.getId(), List.of()))).toList();
    }

    private LoanResponse response(Loan loan, List<LoanInstalment> paid) {
        BigDecimal repaid = Decimals.sum(paid.stream().map(LoanInstalment::getPrincipal).toList());
        return mapper.toLoan(loan, loan.getPrincipal().subtract(repaid), LoanSchedule.of(loan).stream()
                .map(i -> mapper.toInstalment(i, i.number() <= paid.size())).toList());
    }

    /** Records the loan and its voucher (Dr cash or bank, Cr loan). Repeating the same id changes nothing. */
    @Transactional
    public List<LoanResponse> add(LoanRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        check(r);
        if (!loans.existsByTenantIdAndId(tenantId, r.id())) {
            Loan loan = loans.saveAndFlush(new Loan(r.id(), tenantId, r.lender().trim(), r.loanDate(),
                    RegisterPoster.kept(r.principal()), RegisterPoster.kept(r.annualRatePct()), r.months(), r.secured(),
                    r.account(), TenantContext.userId().orElse(null), clock.instant()));
            books.post(tenantId, "LOAN_RECEIVED", loan.getLoanDate(), loan.getId(), "Loan from " + loan.getLender(),
                    List.of(books.debit(tenantId, loan.getAccount(), loan.getPrincipal()),
                            books.credit(tenantId, ledger(loan), loan.getPrincipal())));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LOAN, r.id().toString(),
                    "Added loan from " + loan.getLender()));
        }
        return all(tenantId);
    }

    private void check(LoanRequest r) {
        boolean good = r.id() != null && RegisterPoster.isText(r.lender(), LENDER_MAX) && r.loanDate() != null
                && !r.loanDate().isAfter(today()) && RegisterPoster.isPositive(r.principal())
                && r.annualRatePct() != null && r.annualRatePct().signum() >= 0
                && r.annualRatePct().compareTo(RATE_MAX) <= 0 && r.months() != null && r.months() >= 1
                && r.months() <= MONTHS_MAX && r.account() != null && RegisterPoster.MONEY.contains(r.account());
        if (!good) {
            throw invalid("Check the lender, date, amount, yearly rate, number of months, and that the money came in "
                    + "cash or by bank.");
        }
    }

    /** Books instalment {@code number}; only the next one is accepted and a repeat changes nothing. */
    @Transactional
    public List<LoanResponse> pay(UUID id, int number) {
        UUID tenantId = TenantContext.requireTenantId();
        Loan loan = loans.findForUpdate(tenantId, id).orElseThrow(() ->
                AccountingErrors.notFound("ACCOUNTING_LOAN_NOT_FOUND", "We couldn’t find that loan."));
        int paid = instalments.countByTenantIdAndLoanId(tenantId, id);
        if (number >= 1 && number <= paid) {
            return all(tenantId);
        }
        if (number != paid + 1 || number > loan.getMonths()) {
            throw invalid("Pay the instalments in order.");
        }
        LoanSchedule.Instalment next = LoanSchedule.of(loan).get(paid);
        LoanInstalment row = instalments.saveAndFlush(new LoanInstalment(tenantId, id, number, today(),
                next.principal(), next.interest(), TenantContext.userId().orElse(null), clock.instant()));
        List<Entry> entries = new ArrayList<>();
        if (next.principal().signum() > 0) {
            entries.add(books.debit(tenantId, ledger(loan), next.principal()));
        }
        if (next.interest().signum() > 0) {
            entries.add(books.debit(tenantId, "LOAN_INTEREST", next.interest()));
        }
        if (!entries.isEmpty()) {
            entries.add(books.credit(tenantId, loan.getAccount(), next.total()));
            books.post(tenantId, "LOAN_INSTALMENT", today(), row.getId(),
                    "Instalment " + number + " to " + loan.getLender(), entries);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LOAN, id.toString(),
                "Paid instalment " + number + " to " + loan.getLender()));
        return all(tenantId);
    }

    private static String ledger(Loan loan) {
        return loan.isSecured() ? "LOAN_SECURED" : "LOAN_UNSECURED";
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static MarunthagamException invalid(String message) {
        return AccountingErrors.invalid("ACCOUNTING_LOAN_INVALID", message);
    }
}

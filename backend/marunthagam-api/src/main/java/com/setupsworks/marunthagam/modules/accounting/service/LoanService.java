package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** Loans taken, their monthly reducing-balance instalments and interest booking (ACX-05). */
@Service
public class LoanService {

    @Schema(name = "LoanInstalment")
    public record Instalment(int number, LocalDate dueDate, String emi, String principal, String interest, String balance, boolean paid) {
    }

    @Schema(name = "Loan")
    public record Loan(UUID id, String lender, LocalDate loanDate, String principal, String annualRatePct, int months, boolean secured,
            String outstanding, List<Instalment> schedule) {
    }

    @Schema(name = "LoanRequest")
    public record Input(UUID id, String lender, LocalDate loanDate, @Schema(type = "string") BigDecimal principal, @Schema(type = "string") BigDecimal annualRatePct, Integer months, boolean secured, String account) {
    }

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final JdbcTemplate jdbc;
    private final VoucherStore vouchers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    LoanService(JdbcTemplate jdbc, VoucherStore vouchers, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.vouchers = vouchers;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private VoucherStore.Entry entry(UUID tenantId, String code, String side, BigDecimal amount) {
        return new VoucherStore.Entry(vouchers.systemLedger(tenantId, code, TenantContext.userId().orElse(null), clock.instant()), side, amount);
    }

    private void post(UUID tenantId, String type, LocalDate date, UUID sourceId, String narration, List<VoucherStore.Entry> entries) {
        vouchers.insert(tenantId, null, type, date, type, sourceId, narration, entries, TenantContext.userId().orElse(null), clock.instant());
    }

    private static MarunthagamException bad(String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTING_LOAN_INVALID", message);
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    static List<Instalment> schedule(LocalDate start, BigDecimal principal, BigDecimal annualRatePct, int months, int paid) {
        BigDecimal r = annualRatePct.divide(BigDecimal.valueOf(1200), MathContext.DECIMAL64);
        BigDecimal emi;
        if (r.signum() == 0) {
            emi = principal.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
        } else {
            BigDecimal factor = BigDecimal.ONE.add(r).pow(months, MathContext.DECIMAL64);
            emi = principal.multiply(r).multiply(factor).divide(factor.subtract(BigDecimal.ONE), 2, RoundingMode.HALF_UP);
        }
        List<Instalment> rows = new ArrayList<>();
        BigDecimal balance = money(principal);
        for (int n = 1; n <= months; n++) {
            BigDecimal interest = money(balance.multiply(r));
            BigDecimal part = n == months ? balance : emi.subtract(interest).max(BigDecimal.ZERO).min(balance);
            balance = balance.subtract(part);
            rows.add(new Instalment(n, start.plusMonths(n), money(part.add(interest)).toPlainString(), money(part).toPlainString(),
                    interest.toPlainString(), money(balance).toPlainString(), n <= paid));
        }
        return rows;
    }

    @Transactional(readOnly = true)
    public List<Loan> list() {
        permissions.require(BooksService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return jdbc.query("select * from loan where tenant_id = ? order by loan_date desc, lender", (rs, i) -> {
            UUID id = rs.getObject("id", UUID.class);
            LocalDate date = rs.getDate("loan_date").toLocalDate();
            BigDecimal principal = rs.getBigDecimal("principal");
            int paid = jdbc.queryForObject("select count(*) from loan_instalment where tenant_id = ? and loan_id = ?", Integer.class, tenantId, id);
            BigDecimal repaid = jdbc.queryForObject("select coalesce(sum(principal), 0) from loan_instalment where tenant_id = ? and loan_id = ?", BigDecimal.class, tenantId, id);
            return new Loan(id, rs.getString("lender"), date, money(principal).toPlainString(), rs.getBigDecimal("annual_rate_pct").stripTrailingZeros().toPlainString(),
                    rs.getInt("months"), rs.getBoolean("secured"), money(principal.subtract(repaid)).toPlainString(),
                    schedule(date, principal, rs.getBigDecimal("annual_rate_pct"), rs.getInt("months"), paid));
        }, tenantId);
    }

    /** Records the loan and its voucher (Dr cash or bank, Cr loan). Repeating the same id changes nothing. */
    @Transactional
    public List<Loan> add(Input in) {
        permissions.require(JournalService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.id() == null || in.lender() == null || in.lender().isBlank() || in.lender().trim().length() > 120 || in.loanDate() == null
                || in.loanDate().isAfter(today()) || in.principal() == null || in.principal().signum() <= 0 || in.annualRatePct() == null
                || in.annualRatePct().signum() < 0 || in.annualRatePct().compareTo(HUNDRED) > 0 || in.months() == null || in.months() < 1 || in.months() > 360
                || !List.of("CASH", "BANK_DEFAULT").contains(in.account() == null ? "" : in.account())) {
            throw bad("Check the lender, date, amount, yearly rate, number of months, and that the money came in cash or by bank.");
        }
        UUID by = TenantContext.userId().orElse(null);
        int made = jdbc.update("""
                insert into loan (id, tenant_id, lender, loan_date, principal, annual_rate_pct, months, secured, account, created_by, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing""", in.id(), tenantId, in.lender().trim(), Date.valueOf(in.loanDate()),
                in.principal(), in.annualRatePct(), in.months(), in.secured(), in.account(), by, by);
        if (made == 1) {
            post(tenantId, "LOAN_RECEIVED", in.loanDate(), in.id(), "Loan from " + in.lender().trim(),
                    List.of(entry(tenantId, in.account(), "DR", in.principal()), entry(tenantId, in.secured() ? "LOAN_SECURED" : "LOAN_UNSECURED", "CR", in.principal())));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LOAN, in.id().toString(), "Added loan from " + in.lender().trim()));
        }
        return list();
    }

    /** Books instalment {@code number}; only the next one is accepted and a repeat changes nothing. */
    @Transactional
    public List<Loan> pay(UUID id, int number) {
        permissions.require(JournalService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var row = jdbc.queryForList("select account, secured, lender from loan where tenant_id = ? and id = ? for update", tenantId, id)
                .stream().findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_LOAN_NOT_FOUND", "We couldn’t find that loan."));
        Loan loan = list().stream().filter(l -> l.id().equals(id)).findFirst().orElseThrow();
        Instalment next = loan.schedule().stream().filter(i -> !i.paid()).findFirst().orElse(null);
        if (next == null || number != next.number()) {
            if (loan.schedule().stream().anyMatch(i -> i.number() == number && i.paid())) {
                return list();
            }
            throw bad("Pay the instalments in order.");
        }
        BigDecimal principal = new BigDecimal(next.principal());
        BigDecimal interest = new BigDecimal(next.interest());
        UUID payment = Uuids.v7();
        UUID by = TenantContext.userId().orElse(null);
        jdbc.update("insert into loan_instalment (id, tenant_id, loan_id, number, paid_on, principal, interest, created_by, updated_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                payment, tenantId, id, number, Date.valueOf(today()), principal, interest, by, by);
        List<VoucherStore.Entry> entries = new ArrayList<>();
        if (principal.signum() > 0) {
            entries.add(entry(tenantId, Boolean.TRUE.equals(row.get("secured")) ? "LOAN_SECURED" : "LOAN_UNSECURED", "DR", principal));
        }
        if (interest.signum() > 0) {
            entries.add(entry(tenantId, "LOAN_INTEREST", "DR", interest));
        }
        if (!entries.isEmpty()) {
            entries.add(entry(tenantId, (String) row.get("account"), "CR", principal.add(interest)));
            post(tenantId, "LOAN_INSTALMENT", today(), payment, "Instalment " + number + " to " + row.get("lender"), entries);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LOAN, id.toString(), "Paid instalment " + number + " to " + row.get("lender")));
        return list();
    }
}

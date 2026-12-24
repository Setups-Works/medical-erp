package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.repository.BooksReportQueries;
import com.setupsworks.marunthagam.modules.accounting.service.BooksService.Balance;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The cash book, the bank book and the day book (ACC-06). The cash book is every ledger under the Cash-in-hand group, the bank book every ledger under Bank accounts
 * (found by the group's system code, never by name): the opening, each receipt (Dr) and payment (Cr) in date order with a running balance, and the closing. The day
 * book is every voucher in a period, newest last, filterable by voucher type. A ledger statement is the general ledger of one ledger (ACX-13). Needs accounting.books.view.
 * Periods: From not after To, at most ten years; the cash and bank book show up to 2000 entries and say when more were left out.
 */
@Service
public class BooksReportService {

    static final String CASH = "CASH_IN_HAND";
    static final String BANK = "BANK_ACCOUNTS";
    static final int MAX_ENTRIES = 2000;
    static final int PAGE_MAX = 100;
    private static final Pattern TYPE = Pattern.compile("^[A-Z][A-Z_]{0,29}$");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    @Schema(name = "MoneyBookEntry")
    public record Entry(LocalDate date, UUID voucherId, String voucherType, String narration, String sourceType, UUID sourceId, String ledgerName, String receipt, String payment, String counterName, int counterCount,
            Balance running) {
    }

    @Schema(name = "MoneyBook")
    public record MoneyBook(String kind, LocalDate from, LocalDate to, List<String> ledgers, Balance opening, List<Entry> entries, String totalReceipts, String totalPayments, Balance closing, boolean truncated) {
    }

    @Schema(name = "DayBookRow")
    public record DayRow(UUID id, LocalDate date, String voucherType, String narration, String sourceType, UUID sourceId, String total) {
    }

    @Schema(name = "DayBookPage")
    public record DayBook(LocalDate from, LocalDate to, List<DayRow> items, List<String> types, String totalAmount, int page, int size, long totalItems, int totalPages) {
    }

    private final BooksReportQueries queries;
    private final PermissionChecker permissions;
    private final Clock clock;

    BooksReportService(BooksReportQueries queries, PermissionChecker permissions, Clock clock) {
        this.queries = queries;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MoneyBook moneyBook(String kind, LocalDate from, LocalDate to) {
        permissions.require(BooksService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String group = switch (kind) {
            case "CASH" -> CASH;
            case "BANK" -> BANK;
            default -> throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTING_BOOK_KIND_INVALID", "Choose the cash book or the bank book.");
        };
        LocalDate[] p = period(from, to);
        BigDecimal running = queries.before(tenantId, group, p[0]);
        Balance opening = balance(running);
        BigDecimal receipts = BigDecimal.ZERO;
        BigDecimal payments = BigDecimal.ZERO;
        List<Entry> out = new ArrayList<>();
        var rows = queries.entries(tenantId, group, p[0], p[1], MAX_ENTRIES);
        for (var r : rows) {
            boolean dr = "DR".equals(r.side());
            running = dr ? running.add(r.amount()) : running.subtract(r.amount());
            if (dr) {
                receipts = receipts.add(r.amount());
            } else {
                payments = payments.add(r.amount());
            }
            out.add(new Entry(r.date(), r.voucherId(), r.voucherType(), r.narration(), r.sourceType(), r.sourceId(), r.ledgerName(), dr ? money(r.amount()) : null, dr ? null : money(r.amount()), r.counterName(), r.counterCount(),
                    balance(running)));
        }
        return new MoneyBook(kind, p[0], p[1], queries.ledgers(tenantId, group).stream().map(BooksReportQueries.MoneyLedger::name).toList(), opening, out, money(receipts), money(payments), balance(running), rows.size() >= MAX_ENTRIES);
    }

    @Transactional(readOnly = true)
    public DayBook dayBook(LocalDate from, LocalDate to, String type, int page, int size) {
        permissions.require(BooksService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate[] p = period(from, to);
        String t = type == null || type.isBlank() ? null : type.trim().toUpperCase(Locale.ROOT);
        if (t != null && !TYPE.matcher(t).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTING_VOUCHER_TYPE_INVALID", "Choose a voucher type from the list.");
        }
        int sz = Math.min(Math.max(size, 1), PAGE_MAX);
        long total = queries.dayCount(tenantId, p[0], p[1], t);
        long offset = (long) page * sz;
        List<DayRow> rows = offset >= total ? List.of() : queries.day(tenantId, p[0], p[1], t, (int) offset, sz).stream()
                .map(r -> new DayRow(r.id(), r.date(), r.voucherType(), r.narration(), r.sourceType(), r.sourceId(), money(r.total()))).toList();
        return new DayBook(p[0], p[1], rows, queries.voucherTypes(tenantId), money(queries.dayTotal(tenantId, p[0], p[1], t)), page, sz, total, (int) ((total + sz - 1) / sz));
    }

    /** From defaults to the first of the month of To (today when none), To to today; from not after to; at most ten years. */
    private LocalDate[] period(LocalDate from, LocalDate to) {
        LocalDate end = to == null ? LocalDate.now(clock.withZone(ZONE)) : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        if (start.isAfter(end)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTING_RANGE_INVALID", "The From date must be on or before the To date.").setProperty("field", "from");
        }
        if (start.plusDays(3660).isBefore(end)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ACCOUNTING_RANGE_INVALID", "Choose a period of up to ten years.").setProperty("field", "to");
        }
        return new LocalDate[] { start, end };
    }

    private static Balance balance(BigDecimal signed) {
        return new Balance(money(signed.abs()), signed.signum() == 0 ? null : signed.signum() > 0 ? "DR" : "CR");
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}

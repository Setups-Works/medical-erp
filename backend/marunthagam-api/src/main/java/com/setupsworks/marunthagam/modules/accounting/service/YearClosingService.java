package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.accounting.repository.YearClosingStore;
import com.setupsworks.marunthagam.modules.accounting.repository.YearClosingStore.Closing;
import com.setupsworks.marunthagam.modules.accounting.repository.YearClosingStore.LedgerLine;
import com.setupsworks.marunthagam.modules.accounting.repository.YearClosingStore.StockLine;
import com.setupsworks.marunthagam.modules.accounting.repository.YearClosingStore.Year;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.PeriodLocks;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Financial year management and year-end closing (PLT-04, /finance/year-closing). Reading needs accounting.yearclose.view; starting the next year and closing need
 * accounting.yearclose.manage; reopening needs accounting.yearclose.reopen and a reason. Builder's rules (confidence C, RESEARCHED_ANSWERS.md): the next year of a company
 * starts the day after the latest one ends and runs a year, and may be started when the latest ends within {@code meno.accounting.year-closing.start-ahead-days} (120) days,
 * its number series continue from the earlier year's configuration counting from 1; a year can be closed only after its last day, when the next year exists and every earlier year
 * is closed; closing records the ledgers' balances on the last day, the year's income, expense and net profit, and the stock quantity and value on that day (landed cost, else
 * purchase rate), locks the year's dates (PLT-23) and marks it CLOSED; reopening (not while the next year is closed) unlocks it. The books are one continuous ledger, so balances
 * and stock carry forward by themselves; the snapshot is the record. Not done: closing entries that zero the income and expense ledgers.
 */
@Service
public class YearClosingService {

    public static final String VIEW = "accounting.yearclose.view";
    public static final String MANAGE = "accounting.yearclose.manage";
    public static final String REOPEN = "accounting.yearclose.reopen";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final int STOCK_SHOWN = 200;

    /** Limits that are configuration, not code. */
    @ConfigurationProperties("meno.accounting.year-closing")
    public record Properties(@DefaultValue("120") int startAheadDays) {
    }

    @Schema(name = "YearClosingSummary")
    public record ClosingView(UUID id, String status, String income, String expense, String netProfit, String stockValue, int ledgers, java.time.Instant closedAt, java.time.Instant reopenedAt, String reopenReason, String note) {
    }

    @Schema(name = "FinancialYear")
    public record YearView(UUID id, UUID companyId, String companyName, LocalDate startDate, LocalDate endDate, String status, boolean ended, boolean hasNext, boolean canClose, String closeBlocker, boolean canReopen, long version,
            ClosingView closing) {
    }

    @Schema(name = "FinancialYears")
    public record Years(LocalDate today, List<YearView> items, List<CompanyView> companies) {
    }

    @Schema(name = "YearCompany")
    public record CompanyView(UUID id, String name, boolean canStartNext, String startNextBlocker) {
    }

    @Schema(name = "YearLedgerLine")
    public record LedgerView(UUID ledgerId, String name, String kind, String balance, String side, String yearMovement) {
    }

    @Schema(name = "YearStockLine")
    public record StockView(UUID branchId, UUID itemId, String itemName, String qty, String value) {
    }

    @Schema(name = "YearClosingDetail")
    public record Detail(YearView year, List<LedgerView> ledgers, List<StockView> stock, long stockLines) {
    }

    @Schema(name = "YearStarted")
    public record Started(YearView year, int seriesCopied) {
    }

    private final YearClosingStore store;
    private final PeriodLocks locks;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    YearClosingService(YearClosingStore store, PeriodLocks locks, Properties properties, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.locks = locks;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Years list() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        List<Year> years = store.years(tenantId);
        List<Closing> closings = store.closings(tenantId);
        List<YearView> items = years.stream().map(y -> view(tenantId, y, today, closings)).toList();
        List<CompanyView> companies = new ArrayList<>();
        years.stream().map(Year::companyId).distinct().forEach(cid -> {
            Year latest = years.stream().filter(y -> y.companyId().equals(cid)).max(java.util.Comparator.comparing(Year::end)).orElseThrow();
            String blocker = startBlocker(latest, today);
            companies.add(new CompanyView(cid, latest.companyName(), blocker == null, blocker));
        });
        return new Years(today, items, companies);
    }

    @Transactional(readOnly = true)
    public Detail detail(UUID fyId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Year y = store.year(tenantId, fyId, false).orElseThrow(YearClosingService::notFound);
        var closing = store.latestClosing(tenantId, fyId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "YEAR_CLOSING_NOT_FOUND", "This year has not been closed."));
        List<LedgerView> ledgers = store.savedLedgers(tenantId, closing.id()).stream().map(l -> new LedgerView(l.ledgerId(), l.name(), l.kind(), money(l.balance().abs()), l.balance().signum() == 0 ? null : l.balance().signum() > 0 ? "DR" : "CR", money(l.movement()))).toList();
        List<StockView> stock = store.savedStock(tenantId, closing.id(), STOCK_SHOWN).stream().map(s -> new StockView(s.branchId(), s.itemId(), s.itemName(), qty(s.qty()), money(s.value()))).toList();
        return new Detail(view(tenantId, y, today(), store.closings(tenantId)), ledgers, stock, store.savedStockCount(tenantId, closing.id()));
    }

    /** Starts the next financial year of the company: the day after the latest ends, a year long, with the earlier year's number series counting from 1 again. */
    @Transactional
    public Started startNext(UUID companyId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        List<Year> mine = store.years(tenantId).stream().filter(y -> y.companyId().equals(companyId)).toList();
        if (mine.isEmpty()) {
            throw bad(HttpStatus.BAD_REQUEST, "YEAR_COMPANY_INVALID", "Choose one of your companies.", "companyId");
        }
        Year latest = mine.stream().max(java.util.Comparator.comparing(Year::end)).orElseThrow();
        String blocker = startBlocker(latest, today());
        if (blocker != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "YEAR_START_TOO_EARLY", blocker);
        }
        LocalDate start = latest.end().plusDays(1);
        LocalDate end = start.plusYears(1).minusDays(1);
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        UUID id = store.insertYear(tenantId, companyId, start, end, userId, now);
        int copied = store.copySeries(tenantId, latest.id(), id, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FINANCIAL_YEAR, id, "Started the financial year " + start + " to " + end + " (" + copied + " number series carried over)").after(Map.of("start", start.toString(), "end", end.toString())));
        return new Started(view(tenantId, store.year(tenantId, id, false).orElseThrow(), today(), store.closings(tenantId)), copied);
    }

    @Transactional
    public Detail close(UUID fyId, String noteText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Year y = store.year(tenantId, fyId, true).orElseThrow(YearClosingService::notFound);
        if (Versions.fromIfMatch(ifMatch) != y.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String blocker = closeBlocker(tenantId, y, today());
        if (blocker != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "YEAR_CLOSE_BLOCKED", blocker);
        }
        String note = noteText == null || noteText.isBlank() ? null : noteText.strip().replaceAll("\\s+", " ");
        if (note != null && (note.length() > 200 || CONTROL.matcher(note).find())) {
            throw bad(HttpStatus.BAD_REQUEST, "YEAR_NOTE_INVALID", "Keep the note to 200 characters, on one line.", "note");
        }
        List<LedgerLine> lines = store.ledgerLines(tenantId, y.start(), y.end());
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;
        for (LedgerLine l : lines) {
            if ("INCOME".equals(l.kind())) {
                income = income.subtract(l.movement());
            } else if ("EXPENSE".equals(l.kind())) {
                expense = expense.add(l.movement());
            }
        }
        BigDecimal net = income.subtract(expense);
        List<StockLine> stock = store.stockLines(tenantId, y.companyId(), y.end().plusDays(1).atStartOfDay(ZONE).toInstant());
        BigDecimal stockValue = stock.stream().map(StockLine::value).reduce(BigDecimal.ZERO, BigDecimal::add);
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        UUID lock = locks.lockRange(tenantId, y.companyId(), y.start(), y.end(), "Financial year " + y.start() + " to " + y.end() + " closed");
        UUID closing = store.insertClosing(tenantId, fyId, income, expense, net, stockValue, lines.size(), lock, note, lines, stock, userId, now);
        store.setYearStatus(tenantId, fyId, "CLOSED", userId, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FINANCIAL_YEAR, fyId, "Closed the financial year " + y.start() + " to " + y.end() + ": net profit " + money(net) + ", stock " + money(stockValue))
                .before(Map.of("status", "OPEN")).after(Map.of("status", "CLOSED", "netProfit", money(net), "stockValue", money(stockValue), "closing", closing.toString())));
        return detail(fyId);
    }

    @Transactional
    public Detail reopen(UUID fyId, String reasonText, String ifMatch) {
        permissions.require(REOPEN);
        UUID tenantId = TenantContext.requireTenantId();
        Year y = store.year(tenantId, fyId, true).orElseThrow(YearClosingStore_notFound());
        if (Versions.fromIfMatch(ifMatch) != y.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Closing closing = store.activeClosing(tenantId, fyId, true).orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT, "YEAR_NOT_CLOSED", "This year is not closed."));
        String reason = reasonText == null ? "" : reasonText.strip().replaceAll("\\s+", " ");
        if (reason.length() < 3 || reason.length() > 200 || CONTROL.matcher(reason).find()) {
            throw bad(HttpStatus.BAD_REQUEST, "YEAR_REOPEN_REASON_INVALID", "Say why it is reopened, in 3 to 200 characters.", "reason");
        }
        if (store.nextYear(tenantId, y.companyId(), y.end()).filter(n -> "CLOSED".equals(n.status())).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "YEAR_NEXT_CLOSED", "The next year is closed. Reopen the later year first.");
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        if (closing.lockId() != null) {
            locks.unlockRange(tenantId, closing.lockId(), "Financial year reopened: " + reason);
        }
        store.reopen(tenantId, closing.id(), reason, userId, now);
        store.setYearStatus(tenantId, fyId, "OPEN", userId, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FINANCIAL_YEAR, fyId, "Reopened the financial year " + y.start() + " to " + y.end() + ": " + reason).before(Map.of("status", "CLOSED")).after(Map.of("status", "OPEN", "reason", reason)));
        return detail(fyId);
    }

    // ------------------------------------------------------------------ helpers

    private static java.util.function.Supplier<MarunthagamException> YearClosingStore_notFound() {
        return YearClosingService::notFound;
    }

    private YearView view(UUID tenantId, Year y, LocalDate today, List<Closing> closings) {
        boolean ended = y.end().isBefore(today);
        boolean hasNext = store.nextYear(tenantId, y.companyId(), y.end()).isPresent();
        String blocker = "OPEN".equals(y.status()) ? closeBlocker(tenantId, y, today) : null;
        Closing c = closings.stream().filter(x -> x.fyId().equals(y.id())).reduce((a, b) -> b).orElse(null);
        boolean canReopen = "CLOSED".equals(y.status()) && store.nextYear(tenantId, y.companyId(), y.end()).filter(n -> "CLOSED".equals(n.status())).isEmpty();
        return new YearView(y.id(), y.companyId(), y.companyName(), y.start(), y.end(), y.status(), ended, hasNext, "OPEN".equals(y.status()) && blocker == null, blocker, canReopen, y.version(),
                c == null ? null : new ClosingView(c.id(), c.status(), money(c.income()), money(c.expense()), money(c.netProfit()), money(c.stockValue()), c.ledgers(), c.closedAt(), c.reopenedAt(), c.reopenReason(), c.note()));
    }

    private String closeBlocker(UUID tenantId, Year y, LocalDate today) {
        if (!"OPEN".equals(y.status())) {
            return "This year is already closed.";
        }
        if (!y.end().isBefore(today)) {
            return "A year can be closed after its last day, " + y.end() + ".";
        }
        if (store.nextYear(tenantId, y.companyId(), y.end()).isEmpty()) {
            return "Start the next financial year first, so the balances have somewhere to carry forward to.";
        }
        if (store.earlierOpenYear(tenantId, y.companyId(), y.start())) {
            return "Close the earlier financial year first.";
        }
        return null;
    }

    private String startBlocker(Year latest, LocalDate today) {
        if (latest.end().isAfter(today.plusDays(properties.startAheadDays()))) {
            return "The next year can be started within " + properties.startAheadDays() + " days of the current year's last day, " + latest.end() + ".";
        }
        return null;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "YEAR_NOT_FOUND", "This financial year doesn't exist.");
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String qty(BigDecimal v) {
        return v.setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException bad(HttpStatus status, String code, String message, String field) {
        return new MarunthagamException(status, code, message).setProperty("field", field);
    }

}

package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.accounting.domain.YearClosing;
import com.setupsworks.marunthagam.modules.accounting.dto.response.YearClosingResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.YearListResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.YearResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.YearStartedResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.mapper.YearClosingMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.StockValueRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.YearClosingRepository;
import com.setupsworks.marunthagam.modules.accounting.service.LedgerMovements.LedgerFacts;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYears;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYears.Year;
import com.setupsworks.marunthagam.modules.tenancy.api.PeriodLocks;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/**
 * Financial year management and year-end closing (PLT-04, /finance/year-closing). Reopening needs a reason. Builder's rules (confidence C, RESEARCHED_ANSWERS.md): the next year of a company
 * starts the day after the latest one ends and runs a year, and may be started when the latest ends within {@code meno.accounting.year-closing.start-ahead-days} (120) days,
 * its number series continue from the earlier year's configuration counting from 1; a year can be closed only after its last day, when the next year exists and every earlier year
 * is closed; closing records the ledgers' balances on the last day, the year's income, expense and net profit, and the stock quantity and value on that day (landed cost, else
 * purchase rate), locks the year's dates (PLT-23) and marks it CLOSED; reopening (not while the next year is closed) unlocks it. The books are one continuous ledger, so balances
 * and stock carry forward by themselves; the snapshot is the record. Not done: closing entries that zero the income and expense ledgers.
 */
@Service
public class YearClosingService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final Limit STOCK_SHOWN = Limit.of(200);

    /** Limits that are configuration, not code. */
    @ConfigurationProperties("meno.accounting.year-closing")
    public record Properties(@DefaultValue("120") int startAheadDays, @DefaultValue("true") boolean autoStart,
            @DefaultValue("7") int autoStartDays) {
    }

    private final FinancialYears years;
    private final YearClosingRepository closings;
    private final LedgerMovements ledgers;
    private final StockValueRepository stock;
    private final YearClosingMapper mapper;
    private final PeriodLocks locks;
    private final Properties properties;
    private final AuditRecorder audit;
    private final Clock clock;

    YearClosingService(FinancialYears years, YearClosingRepository closings, LedgerMovements ledgers,
            StockValueRepository stock, YearClosingMapper mapper, PeriodLocks locks, Properties properties,
            AuditRecorder audit, Clock clock) {
        this.years = years;
        this.closings = closings;
        this.ledgers = ledgers;
        this.stock = stock;
        this.mapper = mapper;
        this.locks = locks;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public YearListResponse list() {
        UUID tenantId = TenantContext.requireTenantId();
        List<Year> all = years.years(tenantId);
        List<YearClosing> closed = closings.findByTenantIdOrderByClosedAtAsc(tenantId);
        return new YearListResponse(today(), all.stream().map(y -> response(y, all, closed)).toList(),
                all.stream().map(Year::companyId).distinct().map(id -> company(latest(all, id))).toList());
    }

    private YearListResponse.Company company(Year latest) {
        String blocker = startBlocker(latest);
        return new YearListResponse.Company(latest.companyId(), latest.companyName(), blocker == null, blocker);
    }

    @Transactional(readOnly = true)
    public YearClosingResponse closing(UUID yearId) {
        return detail(TenantContext.requireTenantId(), yearId);
    }

    private YearClosingResponse detail(UUID tenantId, UUID yearId) {
        Year year = years.year(tenantId, yearId).orElseThrow(YearClosingService::notFound);
        YearClosing closing = closings.findFirstByTenantIdAndYearIdOrderByClosedAtDesc(tenantId, yearId).orElseThrow(
                () -> AccountingErrors.notFound("YEAR_CLOSING_NOT_FOUND", "This year has not been closed."));
        return new YearClosingResponse(response(tenantId, year),
                closings.findLedgers(tenantId, closing.getId()).stream().map(mapper::toLedger).toList(),
                closings.findStock(tenantId, closing.getId(), STOCK_SHOWN).stream().map(mapper::toStock).toList(),
                closings.countStock(tenantId, closing.getId()));
    }

    /** Starts the next financial year of the company: the day after the latest ends, a year long. */
    @Transactional
    public YearStartedResponse startNext(UUID companyId) {
        UUID tenantId = TenantContext.requireTenantId();
        List<Year> all = years.years(tenantId);
        if (all.stream().noneMatch(y -> y.companyId().equals(companyId))) {
            throw AccountingErrors.invalid("YEAR_COMPANY_INVALID", "Choose one of your companies.", "companyId");
        }
        Year latest = latest(all, companyId);
        String blocker = startBlocker(latest);
        if (blocker != null) {
            throw AccountingErrors.conflict("YEAR_START_TOO_EARLY", blocker);
        }
        LocalDate start = latest.end().plusDays(1);
        LocalDate end = start.plusYears(1).minusDays(1);
        FinancialYears.Started started = years.startAfter(tenantId, latest, end);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FINANCIAL_YEAR, started.yearId(),
                "Started the financial year " + start + " to " + end + " (" + started.series()
                        + " number series carried over)")
                .after(Map.of("start", start.toString(), "end", end.toString())));
        return new YearStartedResponse(response(tenantId, years.year(tenantId, started.yearId()).orElseThrow()),
                started.series());
    }

    /** Starts the years that begin within {@code autoStartDays}, or should already have begun; returns how many. */
    @Transactional
    public int startDue() {
        LocalDate until = today().plusDays(Math.min(properties.autoStartDays(), properties.startAheadDays()));
        int started = 0;
        for (UUID companyId : years.years(TenantContext.requireTenantId()).stream().map(Year::companyId).distinct().toList()) {
            while (latest(years.years(TenantContext.requireTenantId()), companyId).end().isBefore(until)) {
                startNext(companyId);
                started++;
            }
        }
        return started;
    }

    @Transactional
    public YearClosingResponse close(UUID yearId, String noteText, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Year year = lock(tenantId, yearId, version);
        String blocker = closeBlocker(year, years.years(tenantId));
        if (blocker != null) {
            throw AccountingErrors.conflict("YEAR_CLOSE_BLOCKED", blocker);
        }
        String note = noteText == null || noteText.isBlank() ? null : SearchText.tidy(noteText);
        if (note != null && (note.length() > 200 || CONTROL.matcher(note).find())) {
            throw AccountingErrors.invalid("YEAR_NOTE_INVALID", "Keep the note to 200 characters, on one line.", "note");
        }
        YearClosing closing = record(tenantId, year, note);
        years.close(tenantId, yearId);
        String net = AmountText.two(closing.getNetProfit());
        String stockValue = AmountText.two(closing.getStockValue());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FINANCIAL_YEAR, yearId,
                "Closed the financial year " + year.start() + " to " + year.end() + ": net profit " + net + ", stock "
                        + stockValue)
                .before(Map.of("status", "OPEN")).after(Map.of("status", "CLOSED", "netProfit", net, "stockValue",
                        stockValue, "closing", closing.getId().toString())));
        return detail(tenantId, yearId);
    }

    /** Writes down what the year ends with, and locks its dates. */
    private YearClosing record(UUID tenantId, Year year, String note) {
        List<LedgerFacts> facts = ledgers.facts(tenantId, year.start(), year.end()).stream()
                .filter(l -> l.closing().signum() != 0 || l.movement().signum() != 0).toList();
        UUID lock = locks.lockRange(tenantId, year.companyId(), year.start(), year.end(),
                "Financial year " + year.start() + " to " + year.end() + " closed");
        YearClosing closing = new YearClosing(tenantId, year.id(), movement(facts, "INCOME").negate(),
                movement(facts, "EXPENSE"), lock, note, TenantContext.userId().orElse(null), clock.instant());
        facts.forEach(l -> closing.addLedger(l.id(), l.name(), l.kind(), l.closing(), l.movement()));
        Instant endOfYear = year.end().plusDays(1).atStartOfDay(ZONE).toInstant();
        stock.findItemsBefore(tenantId, year.companyId(), endOfYear).forEach(s ->
                closing.addStock(s.getBranchId(), s.getItemId(), s.getItemName(), s.getQty(), s.getValue()));
        return closings.saveAndFlush(closing);
    }

    private static BigDecimal movement(List<LedgerFacts> facts, String kind) {
        return facts.stream().filter(l -> kind.equals(l.kind())).map(LedgerFacts::movement)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Transactional
    public YearClosingResponse reopen(UUID yearId, String reasonText, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Year year = lock(tenantId, yearId, version);
        YearClosing closing = closings.findActiveForUpdate(tenantId, yearId).orElseThrow(() ->
                AccountingErrors.conflict("YEAR_NOT_CLOSED", "This year is not closed."));
        String reason = reasonText == null ? "" : SearchText.tidy(reasonText);
        if (reason.length() < 3 || reason.length() > 200 || CONTROL.matcher(reason).find()) {
            throw AccountingErrors.invalid("YEAR_REOPEN_REASON_INVALID",
                    "Say why it is reopened, in 3 to 200 characters.", "reason");
        }
        if (next(year, years.years(tenantId)).filter(Year::isClosed).isPresent()) {
            throw AccountingErrors.conflict("YEAR_NEXT_CLOSED", "The next year is closed. Reopen the later year first.");
        }
        if (closing.getLockId() != null) {
            locks.unlockRange(tenantId, closing.getLockId(), "Financial year reopened: " + reason);
        }
        closing.reopen(reason, TenantContext.userId().orElse(null), clock.instant());
        closings.flush();
        years.reopen(tenantId, yearId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FINANCIAL_YEAR, yearId,
                "Reopened the financial year " + year.start() + " to " + year.end() + ": " + reason)
                .before(Map.of("status", "CLOSED")).after(Map.of("status", "OPEN", "reason", reason)));
        return detail(tenantId, yearId);
    }

    private Year lock(UUID tenantId, UUID yearId, long version) {
        Year year = years.lock(tenantId, yearId).orElseThrow(YearClosingService::notFound);
        if (year.version() != version) {
            throw AccountingErrors.changedMeanwhile();
        }
        return year;
    }

    private YearResponse response(UUID tenantId, Year year) {
        return response(year, years.years(tenantId), closings.findByTenantIdOrderByClosedAtAsc(tenantId));
    }

    private YearResponse response(Year year, List<Year> all, List<YearClosing> closed) {
        Optional<Year> next = next(year, all);
        String blocker = year.isOpen() ? closeBlocker(year, all) : null;
        return mapper.toYear(year, year.end().isBefore(today()), next.isPresent(), year.isOpen() && blocker == null,
                blocker, year.isClosed() && next.filter(Year::isClosed).isEmpty(),
                closed.stream().filter(c -> c.getYearId().equals(year.id())).reduce((a, b) -> b).orElse(null));
    }

    private static Optional<Year> next(Year year, List<Year> all) {
        return all.stream().filter(y -> y.companyId().equals(year.companyId())
                && y.start().equals(year.end().plusDays(1))).findFirst();
    }

    private static Year latest(List<Year> all, UUID companyId) {
        return all.stream().filter(y -> y.companyId().equals(companyId)).max(Comparator.comparing(Year::end))
                .orElseThrow();
    }

    /** Why the year can't be closed; null when it can. */
    private String closeBlocker(Year year, List<Year> all) {
        if (!year.isOpen()) {
            return "This year is already closed.";
        }
        if (!year.end().isBefore(today())) {
            return "A year can be closed after its last day, " + year.end() + ".";
        }
        if (next(year, all).isEmpty()) {
            return "Start the next financial year first, so the balances have somewhere to carry forward to.";
        }
        boolean earlierOpen = all.stream().anyMatch(y -> y.companyId().equals(year.companyId())
                && y.end().isBefore(year.start()) && y.isOpen());
        return earlierOpen ? "Close the earlier financial year first." : null;
    }

    /** Why the company's next year can't be started; null when it can. */
    private String startBlocker(Year latest) {
        return latest.end().isAfter(today().plusDays(properties.startAheadDays()))
                ? "The next year can be started within " + properties.startAheadDays()
                        + " days of the current year's last day, " + latest.end() + "." : null;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static MarunthagamException notFound() {
        return AccountingErrors.notFound("YEAR_NOT_FOUND", "This financial year doesn't exist.");
    }
}

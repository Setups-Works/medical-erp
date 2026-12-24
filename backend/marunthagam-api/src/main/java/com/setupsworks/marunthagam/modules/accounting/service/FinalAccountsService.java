package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.repository.FinalAccountsQueries;
import com.setupsworks.marunthagam.modules.accounting.repository.FinalAccountsQueries.LedgerFacts;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Final accounts (ACX-07, /reports/financial): the trading account, profit and loss account and balance sheet for a period, built from the ledgers and their groups. Builder's rules (confidence C,
 * RESEARCHED_ANSWERS.md): the chart's groups say what belongs where (income and expense groups flagged "affects gross profit" are the trading account, the others the profit and loss account); the
 * stock is the stock ledger of Marunthagam (the inventory movements) valued at landed cost, not a ledger balance, so ledgers in the Stock-in-hand group are left out; opening stock is the stock at the end of
 * the day before the period, closing stock at the end of the last day; the balance sheet is as on the last day with the profit of all the books so far, and a line "Stock brought in before the books"
 * keeps it in step when stock existed before the first voucher. Not a statutory format (Schedule III is not applied). Needs accounting.books.view; read-only. Money is a decimal string.
 */
@Service
public class FinalAccountsService {

    @ConfigurationProperties("meno.accounting.final-accounts")
    public record Properties(@DefaultValue("3660") int maxDays) {
    }

    @Schema(name = "FinalAccountsLedger")
    public record LedgerLine(UUID id, String code, String name, String amount) {
    }

    @Schema(name = "FinalAccountsLine")
    public record Line(String label, String amount, List<LedgerLine> ledgers) {
    }

    @Schema(name = "FinalAccountsGroup")
    public record GroupRow(String name, String nature, String debit, String credit, int ledgers) {
    }

    @Schema(name = "FinalAccountsSide")
    public record Side(List<Line> lines, String total) {
    }

    @Schema(name = "FinalAccounts")
    public record FinalAccounts(LocalDate from, LocalDate to, String openingStock, String closingStock, Side tradingDebit, Side tradingCredit, String grossProfit, Side plDebit, Side plCredit, String netProfit,
            Side assets, Side liabilities, boolean balanced, List<GroupRow> groups, List<String> notes) {
    }

    static final String VIEW = BooksService.VIEW;
    private static final String STOCK_GROUP = "STOCK_IN_HAND";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final FinalAccountsQueries queries;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final Clock clock;

    FinalAccountsService(FinalAccountsQueries queries, Properties properties, PermissionChecker permissions, Clock clock) {
        this.queries = queries;
        this.properties = properties;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public FinalAccounts get(LocalDate fromDate, LocalDate toDate) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        LocalDate to = toDate == null ? today : toDate;
        LocalDate from = fromDate == null ? queries.financialYearStart(tenantId, to).orElse(to.withDayOfYear(1)) : fromDate;
        if (from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "FINAL_ACCOUNTS_RANGE_INVALID", "The start date must be on or before the end date.").setProperty("field", "from");
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) > properties.maxDays()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "FINAL_ACCOUNTS_RANGE_TOO_LARGE", "Choose a period of at most " + properties.maxDays() + " days.").setProperty("field", "from");
        }
        List<LedgerFacts> all = queries.ledgers(tenantId, from, to);
        BigDecimal opening = queries.stockValue(tenantId, from.atStartOfDay(ZONE).toInstant());
        BigDecimal closing = queries.stockValue(tenantId, to.plusDays(1).atStartOfDay(ZONE).toInstant());
        List<LedgerFacts> real = all.stream().filter(l -> !STOCK_GROUP.equals(l.groupCode())).toList();

        // Trading account: the gross-profit groups, by group, movement of the period.
        List<Line> tradingDebit = new ArrayList<>(List.of(new Line("Opening stock", money(opening), List.of())));
        List<Line> tradingCredit = new ArrayList<>();
        tradingDebit.addAll(lines(real, "EXPENSE", true, 1, true));
        tradingCredit.addAll(lines(real, "INCOME", true, -1, true));
        tradingCredit.add(new Line("Closing stock", money(closing), List.of()));
        BigDecimal tradeDr = total(tradingDebit);
        BigDecimal tradeCr = total(tradingCredit);
        BigDecimal gross = tradeCr.subtract(tradeDr);

        // Profit and loss: the rest of the income and expense groups.
        List<Line> plDebit = new ArrayList<>();
        List<Line> plCredit = new ArrayList<>();
        if (gross.signum() < 0) {
            plDebit.add(new Line("Gross loss", money(gross.negate()), List.of()));
        } else {
            plCredit.add(new Line("Gross profit", money(gross), List.of()));
        }
        plDebit.addAll(lines(real, "EXPENSE", false, 1, true));
        plCredit.addAll(lines(real, "INCOME", false, -1, true));
        BigDecimal net = total(plCredit).subtract(total(plDebit));

        // Balance sheet as on the last day, with the profit of all the books so far.
        LocalDate booksStart = queries.firstVoucherDate(tenantId);
        BigDecimal before = booksStart == null ? closing : queries.stockValue(tenantId, booksStart.atStartOfDay(ZONE).toInstant());
        BigDecimal ledgerProfit = real.stream().filter(l -> l.nature().equals("INCOME") || l.nature().equals("EXPENSE")).map(LedgerFacts::closing).reduce(BigDecimal.ZERO, BigDecimal::add).negate();
        BigDecimal cumulative = ledgerProfit.add(closing).subtract(before);
        List<Line> assets = new ArrayList<>(lines(real, "ASSET", null, 1, false));
        assets.add(new Line("Stock in hand", money(closing), List.of()));
        List<Line> liabilities = new ArrayList<>();
        liabilities.addAll(lines(real, "EQUITY", null, -1, false));
        liabilities.addAll(lines(real, "LIABILITY", null, -1, false));
        if (before.signum() != 0) {
            liabilities.add(new Line("Stock brought in before the books", money(before), List.of()));
        }
        liabilities.add(new Line(cumulative.signum() >= 0 ? "Profit and loss account (profit so far)" : "Profit and loss account (loss so far)", money(cumulative), List.of()));
        BigDecimal assetTotal = total(assets);
        BigDecimal liabilityTotal = total(liabilities);

        // Group register: every group with the closing balance of its ledgers.
        Map<String, BigDecimal[]> groups = new LinkedHashMap<>();
        Map<String, String> natures = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (LedgerFacts l : real) {
            String key = l.groupName() == null ? "(No group) " + l.nature() : l.groupName();
            groups.computeIfAbsent(key, k -> new BigDecimal[] { BigDecimal.ZERO }); // signed closing, Dr positive
            groups.get(key)[0] = groups.get(key)[0].add(l.closing());
            natures.putIfAbsent(key, l.nature());
            counts.merge(key, 1, Integer::sum);
        }
        List<GroupRow> groupRows = new ArrayList<>();
        groups.forEach((k, v) -> groupRows.add(new GroupRow(k, natures.get(k), v[0].signum() > 0 ? money(v[0]) : null, v[0].signum() < 0 ? money(v[0].negate()) : null, counts.get(k))));
        List<String> notes = new ArrayList<>(List.of("Stock is valued at the batches' landed cost from the stock movements, not from a ledger.", "The balance sheet carries the profit of all the books so far, not only this period."));
        if (all.stream().anyMatch(l -> STOCK_GROUP.equals(l.groupCode()) && l.closing().signum() != 0)) {
            notes.add("A ledger in the Stock-in-hand group has a balance; it is left out so stock is not counted twice.");
        }
        return new FinalAccounts(from, to, money(opening), money(closing), new Side(tradingDebit, money(tradeDr)), new Side(tradingCredit, money(tradeCr)), money(gross), new Side(plDebit, money(total(plDebit))),
                new Side(plCredit, money(total(plCredit))), money(net), new Side(assets, money(assetTotal)), new Side(liabilities, money(liabilityTotal)), assetTotal.setScale(2, RoundingMode.HALF_UP).compareTo(liabilityTotal.setScale(2, RoundingMode.HALF_UP)) == 0,
                groupRows, notes);
    }

    /** One line per group of the nature (and gross-profit flag when given); the amount is the period's movement (or the closing balance) turned to its natural side by {@code sign}. Empty groups are left out. */
    private static List<Line> lines(List<LedgerFacts> all, String nature, Boolean grossProfit, int sign, boolean movement) {
        Map<String, List<LedgerFacts>> by = new LinkedHashMap<>();
        for (LedgerFacts l : all) {
            if (l.nature().equals(nature) && (grossProfit == null || l.affectsGrossProfit() == grossProfit)) {
                by.computeIfAbsent(l.groupName() == null ? "Other" : l.groupName(), k -> new ArrayList<>()).add(l);
            }
        }
        List<Line> out = new ArrayList<>();
        by.forEach((group, ledgers) -> {
            List<LedgerLine> ledgerLines = new ArrayList<>();
            BigDecimal sum = BigDecimal.ZERO;
            for (LedgerFacts l : ledgers) {
                BigDecimal v = (movement ? l.movement() : l.closing()).multiply(BigDecimal.valueOf(sign));
                if (v.signum() != 0) {
                    ledgerLines.add(new LedgerLine(l.id(), l.code(), l.name(), money(v)));
                    sum = sum.add(v);
                }
            }
            if (!ledgerLines.isEmpty()) {
                out.add(new Line(group, money(sum), ledgerLines));
            }
        });
        return out;
    }

    private static BigDecimal total(List<Line> lines) {
        return lines.stream().map(l -> new BigDecimal(l.amount())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}

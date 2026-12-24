package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.api.PartyDirectory;
import com.setupsworks.marunthagam.modules.party.api.PartyDirectory.PartyName;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The finance ledgers (PTY-06, /finance/ledgers/customers = receivables, /finance/ledgers/suppliers = payables): every
 * party that owes, or is owed, with its balance and ageing, largest first. Each row is exactly what that party's own
 * Outstanding page shows (the same service, the same FIFO and buckets), so a number here always matches the page it links
 * to. Only parties on the owed side are listed (a customer who owes us, a supplier we owe); advances and nil balances are
 * not, and the note says so. Needs {@code party.outstanding.view}; tenant from the token only.
 */
@Service
public class PartyBalancesService {

    public static final String VIEW = SupplierOutstandingService.VIEW;

    @Schema(name = "PartyBalanceRow")
    public record Row(UUID id, String code, String name, String balance, String overdue, String notYetDue,
            List<String> buckets) {
    }

    @Schema(name = "PartyBalanceBucket")
    public record Bucket(String label, String amount) {
    }

    @Schema(name = "PartyBalances")
    public record Balances(LocalDate asOf, String side, List<Row> items, List<Bucket> ageing, String total,
            String overdue, long parties, boolean cutShort, List<String> notes, int page, int size, long totalItems,
            int totalPages) {
    }

    private record Figures(String amount, String side, String overdue, String notYetDue, List<Bucket> buckets) {
    }

    private final PartyDirectory directory;
    private final CustomerOutstandingService customers;
    private final SupplierOutstandingService suppliers;
    private final PartyBalancesProperties properties;
    private final PermissionChecker permissions;
    private final java.time.Clock clock;

    PartyBalancesService(PartyDirectory directory, CustomerOutstandingService customers,
            SupplierOutstandingService suppliers, PartyBalancesProperties properties, PermissionChecker permissions, java.time.Clock clock) {
        this.clock = clock;
        this.directory = directory;
        this.customers = customers;
        this.suppliers = suppliers;
        this.properties = properties;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public Balances receivables(String q, LocalDate asOf, boolean overdueOnly, int page, int size) {
        return receivables(q, asOf, overdueOnly, page, size, true);
    }

    private Balances receivables(String q, LocalDate asOf, boolean overdueOnly, int page, int size, boolean capped) {
        return build(capped, false, "DR", q, asOf, overdueOnly, page, size, (p, day) -> {
            var o = customers.compute(p.id(), day, null, 0, 1);
            var t = o.totals();
            return new Figures(t.outstanding(), t.outstandingSide(), t.overdue(), t.notYetDue(),
                    o.ageing().buckets().stream().map(b -> new Bucket(b.label(), b.amount())).toList());
        });
    }

    @Transactional(readOnly = true)
    public Balances payables(String q, LocalDate asOf, boolean overdueOnly, int page, int size) {
        return payables(q, asOf, overdueOnly, page, size, true);
    }

    private Balances payables(String q, LocalDate asOf, boolean overdueOnly, int page, int size, boolean capped) {
        return build(capped, true, "CR", q, asOf, overdueOnly, page, size, (p, day) -> {
            var o = suppliers.compute(p.id(), day, null, 0, 1);
            var t = o.totals();
            return new Figures(t.outstanding(), t.outstandingSide(), t.overdue(), t.notYetDue(),
                    o.ageing().buckets().stream().map(b -> new Bucket(b.label(), b.amount())).toList());
        });
    }

    /** Every party with a balance in one list, for grouped reports. Checks {@link #VIEW} like the paged lists. */
    Balances everything(boolean supplier, LocalDate asOf) {
        permissions.require(VIEW);
        int all = Math.max(properties.scanLimit(), properties.maxPageSize());
        return supplier ? payables(null, asOf, false, 0, all, false) : receivables(null, asOf, false, 0, all, false);
    }

    private Balances build(boolean capped, boolean supplier, String owedSide, String q, LocalDate asOf, boolean overdueOnly, int page,
            int size, java.util.function.BiFunction<PartyName, LocalDate, Figures> figures) {
        permissions.require(VIEW);
        if (page < 0 || size < 1 || (capped && size > properties.maxPageSize())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_BALANCES_PAGE_INVALID",
                    "Choose a page size from 1 to " + properties.maxPageSize() + ".");
        }
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate day = SupplierBooks.resolveAsOf(asOf, clock);
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        List<PartyName> all = directory.all(tenantId).stream().filter(p -> p.supplier() == supplier)
                .filter(p -> needle.isEmpty() || p.name().toLowerCase(Locale.ROOT).contains(needle)
                        || (p.code() != null && p.code().toLowerCase(Locale.ROOT).contains(needle)))
                .sorted(Comparator.comparing(PartyName::name, String.CASE_INSENSITIVE_ORDER)).toList();
        boolean cut = all.size() > properties.scanLimit();
        List<Row> rows = new ArrayList<>();
        List<Bucket> ageing = null;
        BigDecimal[] sums = null;
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal overdue = BigDecimal.ZERO;
        for (PartyName p : all.stream().limit(properties.scanLimit()).toList()) {
            Figures f;
            try {
                f = figures.apply(p, day);
            } catch (MarunthagamException e) {
                if (e.status() != HttpStatus.NOT_FOUND) {
                    throw e;
                }
                continue; // a party that is not a customer / supplier any more (merged, doctor): nothing to list
            }
            BigDecimal amount = new BigDecimal(f.amount());
            if (!owedSide.equals(f.side()) || amount.signum() <= 0) {
                continue;
            }
            BigDecimal late = new BigDecimal(f.overdue());
            if (overdueOnly && late.signum() <= 0) {
                continue;
            }
            if (sums == null) {
                sums = new BigDecimal[f.buckets().size()];
                java.util.Arrays.fill(sums, BigDecimal.ZERO);
                ageing = f.buckets();
            }
            for (int i = 0; i < sums.length && i < f.buckets().size(); i++) {
                sums[i] = sums[i].add(new BigDecimal(f.buckets().get(i).amount()));
            }
            total = total.add(amount);
            overdue = overdue.add(late);
            rows.add(new Row(p.id(), p.code(), p.name(), f.amount(), f.overdue(), f.notYetDue(),
                    f.buckets().stream().map(Bucket::amount).toList()));
        }
        rows.sort(Comparator.comparing((Row r) -> new BigDecimal(r.balance())).reversed()
                .thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER));
        List<Bucket> sumBuckets = new ArrayList<>();
        if (ageing != null) {
            for (int i = 0; i < ageing.size(); i++) {
                sumBuckets.add(new Bucket(ageing.get(i).label(), money(sums[i])));
            }
        }
        int from = Math.min(page * size, rows.size());
        List<Row> slice = rows.subList(from, Math.min(from + size, rows.size()));
        List<String> notes = new ArrayList<>();
        notes.add(supplier ? "Suppliers we owe money to, largest first. Advances paid to a supplier are not listed."
                : "Customers who owe us money, largest first. Advances received from a customer are not listed.");
        if (cut) {
            notes.add("This business has more parties than one list covers (" + properties.scanLimit()
                    + "); narrow it with the search box.");
        }
        return new Balances(day, owedSide, slice, sumBuckets, money(total),
                money(overdue), rows.size(), cut, notes, page, size, rows.size(),
                (int) Math.ceil(rows.size() / (double) size));
    }

    private static String money(BigDecimal v) {
        return v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }
}

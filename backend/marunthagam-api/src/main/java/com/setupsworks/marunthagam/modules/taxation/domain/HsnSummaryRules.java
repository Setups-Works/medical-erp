package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure rules of the HSN summary (GST-02): the range check and the grouping of posted-invoice lines the way GSTR-1 table
 * 12 groups outward supplies: by HSN, unit and GST rate. No database, no Spring; exact {@link BigDecimal} maths only.
 * The rules here are the builder's own (Prakalya / CA to confirm), see the taxation AGENTS.md.
 */
public final class HsnSummaryRules {

    private HsnSummaryRules() {
    }

    /** What the store reads: the lines of one medicine in one (HSN, unit, rate) group, already summed in SQL. */
    public record ItemLines(String hsn, UUID itemId, String itemName, String unitCode, String unitLabel,
            BigDecimal gstRate, long lineCount, BigDecimal qty, BigDecimal freeQty, BigDecimal taxable,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal lineTotal) {
    }

    /**
     * One report row. {@code hsn} is null for the "no HSN" row ({@code missing}); a medicine's HSN is shown as stored,
     * never cut to 4 or 6 digits. Cess is always 0: a sales line has no cess column.
     */
    public record Group(String hsn, boolean missing, String description, int itemCount, String unitCode,
            String unitLabel, BigDecimal rate, long lineCount, BigDecimal totalQty, BigDecimal totalValue,
            BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess) {
    }

    public record Totals(BigDecimal totalValue, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst,
            BigDecimal cess, BigDecimal totalTax, long lineCount, long missingHsnLines) {
    }

    public record Grouped(List<Group> groups, Totals totals) {
    }

    /** From and to are both set, from is not after to. */
    public static boolean orderValid(LocalDate from, LocalDate to) {
        return from != null && to != null && !from.isAfter(to);
    }

    /** Days from..to counting both ends. */
    public static long days(LocalDate from, LocalDate to) {
        return ChronoUnit.DAYS.between(from, to) + 1;
    }

    private record Key(String hsn, String unitCode, BigDecimal rate) {
    }

    /** Rows sorted by HSN (the "no HSN" row last), then rate, then unit. Quantity is paid plus free quantity. */
    public static Grouped group(List<ItemLines> lines) {
        Map<Key, List<ItemLines>> byKey = new LinkedHashMap<>();
        for (ItemLines l : lines) {
            String hsn = l.hsn() == null || l.hsn().isBlank() ? null : l.hsn().trim();
            // strip zeros so 5 and 5.0000 (the same rate) land in one row
            Key key = new Key(hsn, l.unitCode(), l.gstRate().stripTrailingZeros());
            byKey.computeIfAbsent(key, k -> new ArrayList<>()).add(l);
        }
        List<Group> groups = new ArrayList<>();
        for (Map.Entry<Key, List<ItemLines>> e : byKey.entrySet()) {
            groups.add(sum(e.getKey(), e.getValue()));
        }
        groups.sort(Comparator.comparing((Group g) -> g.hsn() == null ? 1 : 0)
                .thenComparing(Group::hsn, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Group::rate)
                .thenComparing(Group::unitCode, Comparator.nullsLast(Comparator.naturalOrder())));
        return new Grouped(groups, totals(groups));
    }

    private static Group sum(Key key, List<ItemLines> rows) {
        BigDecimal qty = BigDecimal.ZERO;
        BigDecimal value = BigDecimal.ZERO;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        long lineCount = 0;
        Set<UUID> items = new java.util.LinkedHashSet<>();
        String firstName = null;
        for (ItemLines r : rows) {
            qty = qty.add(r.qty()).add(r.freeQty());
            value = value.add(r.lineTotal());
            taxable = taxable.add(r.taxable());
            cgst = cgst.add(r.cgst());
            sgst = sgst.add(r.sgst());
            igst = igst.add(r.igst());
            lineCount += r.lineCount();
            if (items.add(r.itemId()) && firstName == null) {
                firstName = r.itemName();
            }
        }
        // One medicine: its name. Several: just the count, since a GSTR-1 row covers many medicines of one HSN.
        String description = items.size() == 1 ? firstName : items.size() + " medicines";
        return new Group(key.hsn(), key.hsn() == null, description, items.size(), rows.get(0).unitCode(),
                rows.get(0).unitLabel(),
                key.rate().setScale(Math.max(2, key.rate().scale()), java.math.RoundingMode.UNNECESSARY), lineCount,
                money(qty), money(value), money(taxable), money(cgst), money(sgst), money(igst), money(BigDecimal.ZERO));
    }

    private static Totals totals(List<Group> groups) {
        BigDecimal value = BigDecimal.ZERO;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        long lines = 0;
        long missing = 0;
        for (Group g : groups) {
            value = value.add(g.totalValue());
            taxable = taxable.add(g.taxable());
            cgst = cgst.add(g.cgst());
            sgst = sgst.add(g.sgst());
            igst = igst.add(g.igst());
            lines += g.lineCount();
            if (g.missing()) {
                missing += g.lineCount();
            }
        }
        BigDecimal tax = cgst.add(sgst).add(igst);
        return new Totals(money(value), money(taxable), money(cgst), money(sgst), money(igst), money(BigDecimal.ZERO),
                money(tax), lines, missing);
    }

    /** Money and quantity at 4 dp, as stored (API_GUIDELINES.md: a decimal string, never a JSON number). */
    public static BigDecimal money(BigDecimal v) {
        return v.setScale(4, java.math.RoundingMode.HALF_EVEN);
    }
}

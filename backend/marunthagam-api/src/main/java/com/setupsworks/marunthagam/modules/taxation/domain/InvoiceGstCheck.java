package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.setupsworks.marunthagam.common.gst.Gstin;

/**
 * GST field checks of one invoice before or after posting (GST-11). Pure: the caller loads the invoice and the
 * tenant's HSN rates. The rules come from VALIDATION_AND_BUSINESS_RULES.md section 5 ("invoice fails validation if
 * GSTIN / state / HSN / rate inconsistent") and CALCULATIONS.md sections 3 and 4 (tax per line to 2 dp, intra-state
 * when the supplier's state is the place of supply, round-off within half a rupee).
 *
 * <p>Builder's choices, on Hub #1142 for Prakalya to confirm: amounts may differ by up to {@link #TOLERANCE} (the
 * odd-paisa CGST / SGST split is still "VERIFY"); an HSN is covered by a rate row for the same code or its first 6 or
 * 4 digits (longest wins); an unregistered supplier charging GST is a warning; the grand total is taxable + taxes +
 * cess + round-off. The 4 / 6 digit HSN turnover rule (open CA question) is not checked.
 */
public final class InvoiceGstCheck {

    /** Rupee difference allowed between a stored amount and the one recomputed from it (builder's choice). */
    public static final BigDecimal TOLERANCE = new BigDecimal("0.01");
    /** CALCULATIONS.md section 3: the grand total is rounded to the nearest rupee, so round-off stays within this. */
    public static final BigDecimal ROUND_OFF_LIMIT = new BigDecimal("0.50");

    public static final String ERROR = "ERROR";
    public static final String WARNING = "WARNING";

    public static final String INTRA = "INTRA_STATE";
    public static final String INTER = "INTER_STATE";
    public static final String UNKNOWN = "UNKNOWN";

    private static final int MONEY_SCALE = 2;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private InvoiceGstCheck() {
    }

    public record Invoice(String branchStateCode, String supplierGstin, String supplierStateCode, LocalDate taxDate,
            BigDecimal taxableTotal, BigDecimal cgstTotal, BigDecimal sgstTotal, BigDecimal igstTotal,
            BigDecimal cessTotal, BigDecimal roundOff, BigDecimal grandTotal, List<Line> lines) {
    }

    public record Line(int lineNo, String itemName, String hsn, BigDecimal taxable, BigDecimal gstRate, BigDecimal cgst,
            BigDecimal sgst, BigDecimal igst, BigDecimal lineTotal) {
    }

    /** {@code lineNo} null = the invoice as a whole. */
    public record Issue(String code, String severity, Integer lineNo, String message) {
    }

    /** The rate the masters give a line: which HSN row matched and its percentage. */
    public record ExpectedRate(String hsn, BigDecimal rate, BigDecimal cess) {
    }

    public record LineResult(Line line, ExpectedRate expected) {
    }

    public record Result(String supplyType, List<Issue> issues, List<LineResult> lines) {

        public long errors() {
            return issues.stream().filter(i -> ERROR.equals(i.severity())).count();
        }

        public long warnings() {
            return issues.stream().filter(i -> WARNING.equals(i.severity())).count();
        }
    }

    /** One row of the tenant's HSN to rate mapping. */
    public record RateRow(String hsn, BigDecimal rate, BigDecimal cess, LocalDate validFrom, LocalDate validTo) {
    }

    /** The tenant's HSN rates, looked up by a medicine's HSN on a day. */
    public static final class RateBook {

        private final Map<String, List<RateRow>> byHsn = new HashMap<>();

        public RateBook(Collection<RateRow> rows) {
            rows.forEach(r -> byHsn.computeIfAbsent(r.hsn(), k -> new ArrayList<>()).add(r));
        }

        /** The HSN codes worth loading for these medicine HSNs: each code and its 6 and 4 digit heads. */
        public static List<String> candidates(Collection<String> hsns) {
            return hsns.stream().filter(h -> h != null && !h.isBlank()).flatMap(h -> heads(h).stream()).distinct()
                    .sorted().toList();
        }

        public Optional<ExpectedRate> find(String hsn, LocalDate day) {
            if (hsn == null || hsn.isBlank()) {
                return Optional.empty();
            }
            for (String code : heads(hsn)) {
                Optional<RateRow> row = byHsn.getOrDefault(code, List.of()).stream()
                        .filter(r -> TaxRules.covers(r.validFrom(), r.validTo(), day))
                        .max(Comparator.comparing(RateRow::validFrom));
                if (row.isPresent()) {
                    return Optional.of(new ExpectedRate(code, row.get().rate(), row.get().cess()));
                }
            }
            return Optional.empty();
        }

        /** Longest first: the code itself, then its first 6, then its first 4 digits. */
        private static List<String> heads(String hsn) {
            String h = hsn.trim();
            List<String> out = new ArrayList<>();
            out.add(h);
            for (int len : new int[] { 6, 4 }) {
                if (h.length() > len) {
                    out.add(h.substring(0, len));
                }
            }
            return out;
        }
    }

    /** Where the goods come from, for the place of supply: the GSTIN's state, else the party's state. */
    public static String supplyType(String branchStateCode, String supplierGstin, String supplierStateCode) {
        String from = Gstin.hasValidFormat(supplierGstin) ? Gstin.stateCode(supplierGstin) : supplierStateCode;
        if (from == null || branchStateCode == null) {
            return UNKNOWN;
        }
        return from.equals(branchStateCode) ? INTRA : INTER;
    }

    public static Result check(Invoice inv, RateBook rates) {
        List<Issue> issues = new ArrayList<>();
        String supplyType = supplyType(inv.branchStateCode(), inv.supplierGstin(), inv.supplierStateCode());
        BigDecimal headerTax = sum(inv.cgstTotal(), inv.sgstTotal(), inv.igstTotal(), inv.cessTotal());

        String gstin = inv.supplierGstin();
        if (gstin == null) {
            if (supplyType.equals(UNKNOWN)) {
                issues.add(error("SUPPLIER_STATE_MISSING", null, "The supplier has no GSTIN and no state, so CGST + SGST "
                        + "or IGST can't be decided. Add the supplier's state."));
            }
            if (headerTax.signum() > 0) {
                issues.add(new Issue("UNREGISTERED_SUPPLIER_TAX", WARNING, null,
                        "The supplier has no GSTIN but GST is charged. Add the GSTIN or check the bill."));
            }
        } else if (!Gstin.hasValidCheckCharacter(gstin)) {
            issues.add(error("SUPPLIER_GSTIN_INVALID", null,
                    "The supplier's GSTIN " + gstin + " fails the check character. Correct it in the supplier master."));
        } else if (inv.supplierStateCode() != null && !Gstin.stateCode(gstin).equals(inv.supplierStateCode())) {
            issues.add(error("SUPPLIER_STATE_MISMATCH", null, "The supplier's GSTIN starts with "
                    + Gstin.stateCode(gstin) + " but their state is " + inv.supplierStateCode() + "."));
        }

        if (inv.lines().isEmpty()) {
            issues.add(new Issue("NO_LINES", WARNING, null, "The invoice has no lines."));
        }

        List<LineResult> lineResults = new ArrayList<>();
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        for (Line l : inv.lines()) {
            taxable = taxable.add(l.taxable());
            cgst = cgst.add(l.cgst());
            sgst = sgst.add(l.sgst());
            igst = igst.add(l.igst());
            ExpectedRate expected = checkLine(l, inv.taxDate(), supplyType, rates, issues);
            lineResults.add(new LineResult(l, expected));
        }

        if (!inv.lines().isEmpty()) {
            List<String> off = new ArrayList<>();
            if (differs(inv.taxableTotal(), taxable)) {
                off.add("taxable " + money(inv.taxableTotal()) + " vs lines " + money(taxable));
            }
            if (differs(inv.cgstTotal(), cgst)) {
                off.add("CGST " + money(inv.cgstTotal()) + " vs lines " + money(cgst));
            }
            if (differs(inv.sgstTotal(), sgst)) {
                off.add("SGST " + money(inv.sgstTotal()) + " vs lines " + money(sgst));
            }
            if (differs(inv.igstTotal(), igst)) {
                off.add("IGST " + money(inv.igstTotal()) + " vs lines " + money(igst));
            }
            if (!off.isEmpty()) {
                issues.add(error("HEADER_TOTALS", null, "The invoice totals don't match its lines: "
                        + String.join("; ", off) + "."));
            }
        }
        if (inv.roundOff().abs().compareTo(ROUND_OFF_LIMIT) > 0) {
            issues.add(error("ROUND_OFF_LIMIT", null,
                    "Round-off " + money(inv.roundOff()) + " is more than " + money(ROUND_OFF_LIMIT) + "."));
        }
        BigDecimal grand = sum(inv.taxableTotal(), headerTax, inv.roundOff());
        if (differs(inv.grandTotal(), grand)) {
            issues.add(error("GRAND_TOTAL", null, "The grand total " + money(inv.grandTotal())
                    + " should be " + money(grand) + " (taxable + GST + cess + round-off)."));
        }
        return new Result(supplyType, List.copyOf(issues), List.copyOf(lineResults));
    }

    /** A party master's GSTIN problem (GST-11 masters check), or empty when the GSTIN and state agree. */
    public static Optional<Issue> partyGstin(String gstin, String stateCode) {
        if (!Gstin.hasValidCheckCharacter(gstin)) {
            return Optional.of(error("GSTIN_INVALID", null, "GSTIN " + gstin + " fails the check character."));
        }
        if (stateCode == null) {
            return Optional.of(error("STATE_MISSING", null, "No state is set; the GSTIN says " + Gstin.stateCode(gstin)
                    + "."));
        }
        if (!Gstin.stateCode(gstin).equals(stateCode)) {
            return Optional.of(error("STATE_MISMATCH", null, "The GSTIN starts with " + Gstin.stateCode(gstin)
                    + " but the state is " + stateCode + "."));
        }
        return Optional.empty();
    }

    private static ExpectedRate checkLine(Line l, LocalDate day, String supplyType, RateBook rates, List<Issue> issues) {
        int n = l.lineNo();
        String who = "Line " + n + " (" + l.itemName() + ")";
        if (INTRA.equals(supplyType) && l.igst().signum() > 0) {
            issues.add(error("WRONG_TAX_TYPE", n, who + ": the supplier is in your state, so the tax is CGST + SGST, "
                    + "not IGST."));
        } else if (INTER.equals(supplyType) && (l.cgst().signum() > 0 || l.sgst().signum() > 0)) {
            issues.add(error("WRONG_TAX_TYPE", n, who + ": the supplier is in another state, so the tax is IGST, "
                    + "not CGST + SGST."));
        }
        if (differs(l.cgst(), l.sgst())) {
            issues.add(error("CGST_SGST_SPLIT", n, who + ": CGST " + money(l.cgst()) + " and SGST " + money(l.sgst())
                    + " should be equal halves."));
        }

        ExpectedRate expected = null;
        if (l.hsn() == null || l.hsn().isBlank()) {
            issues.add(error("HSN_MISSING", n, who + ": the medicine has no HSN code. Add it in the medicine master."));
        } else {
            expected = rates.find(l.hsn(), day).orElse(null);
            if (expected == null) {
                issues.add(error("HSN_NO_RATE", n, who + ": HSN " + l.hsn() + " has no GST rate on " + day
                        + ". Add it in GST configuration."));
            } else if (expected.rate().compareTo(l.gstRate()) != 0) {
                issues.add(error("RATE_MISMATCH", n, who + ": charged " + TaxRules.show(l.gstRate()) + "% but HSN "
                        + expected.hsn() + " is " + TaxRules.show(expected.rate()) + "% on " + day + "."));
            }
        }

        BigDecimal tax = sum(l.cgst(), l.sgst(), l.igst());
        BigDecimal due = l.taxable().multiply(l.gstRate()).divide(HUNDRED, MONEY_SCALE, RoundingMode.HALF_UP);
        if (differs(tax, due)) {
            issues.add(error("TAX_AMOUNT", n, who + ": GST " + money(tax) + " should be " + money(due) + " ("
                    + TaxRules.show(l.gstRate()) + "% of " + money(l.taxable()) + ")."));
        }
        BigDecimal total = l.taxable().add(tax);
        if (differs(l.lineTotal(), total)) {
            issues.add(error("LINE_TOTAL", n, who + ": the line total " + money(l.lineTotal()) + " should be "
                    + money(total) + " (taxable + GST)."));
        }
        return expected;
    }

    private static Issue error(String code, Integer lineNo, String message) {
        return new Issue(code, ERROR, lineNo, message);
    }

    private static boolean differs(BigDecimal a, BigDecimal b) {
        return a.subtract(b).abs().compareTo(TOLERANCE) > 0;
    }

    private static BigDecimal sum(BigDecimal... values) {
        BigDecimal s = BigDecimal.ZERO;
        for (BigDecimal v : values) {
            s = s.add(v);
        }
        return s;
    }

    private static String money(BigDecimal v) {
        return v.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}

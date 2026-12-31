package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.reporting.service.PartyBalancesService.Balances;
import com.setupsworks.marunthagam.modules.reporting.service.PartyBalancesService.Row;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.stereotype.Service;

/**
 * CSV download of the outstanding and ageing report (RPT-07): the receivables or the payables with the screen's filters (search, as-of date, overdue only), one row per party, every ageing bucket
 * as its own column, and the totals as the last row. Needs reporting.outstanding.export and party.outstanding.view; audited by the export framework (RPT-16). The figures are the party pages' own,
 * so the file equals the screen. A business with more parties than the scan limit gets the same "cut short" note the screen shows, as the last line of the file.
 */
@Service
public class PartyBalancesExportService {

    public static final String EXPORT = "reporting.outstanding.export";

    private final PartyBalancesService balances;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;

    PartyBalancesExportService(PartyBalancesService balances, ReportExporter exporter, PermissionChecker permissions) {
        this.balances = balances;
        this.exporter = exporter;
        this.permissions = permissions;
    }

    public long export(boolean suppliers, String q, LocalDate asOf, boolean overdueOnly, Sink sink) {
        permissions.require(EXPORT);
        Balances data = balances.everything(suppliers, asOf);
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        List<Row> kept = data.items().stream()
                .filter(r -> needle.isEmpty() || (r.name() != null && r.name().toLowerCase(Locale.ROOT).contains(needle)) || (r.code() != null && r.code().toLowerCase(Locale.ROOT).contains(needle)))
                .filter(r -> !overdueOnly || new BigDecimal(r.overdue()).signum() > 0).toList();
        List<String> header = new ArrayList<>(List.of(suppliers ? "Supplier" : "Customer", "Code", suppliers ? "We owe" : "Owes us", "Overdue", "Not yet due"));
        data.ageing().forEach(b -> header.add(b.label()));
        List<List<String>> rows = new ArrayList<>();
        for (Row r : kept) {
            List<String> cells = new ArrayList<>(List.of(r.name(), r.code() == null ? "" : r.code(), two(r.balance()), two(r.overdue()), two(r.notYetDue())));
            r.buckets().forEach(b -> cells.add(two(b)));
            rows.add(cells);
        }
        // The totals of what the file shows, never of what was filtered out.
        BigDecimal total = sum(kept, 0);
        BigDecimal over = BigDecimal.ZERO;
        BigDecimal notDue = BigDecimal.ZERO;
        BigDecimal[] sums = new BigDecimal[data.ageing().size()];
        java.util.Arrays.fill(sums, BigDecimal.ZERO);
        for (Row r : kept) {
            over = over.add(new BigDecimal(r.overdue()));
            notDue = notDue.add(new BigDecimal(r.notYetDue()));
            for (int i = 0; i < sums.length && i < r.buckets().size(); i++) {
                sums[i] = sums[i].add(new BigDecimal(r.buckets().get(i)));
            }
        }
        List<String> totalRow = new ArrayList<>(List.of("Total", "", total.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(), over.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(), notDue.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()));
        for (BigDecimal s : sums) {
            totalRow.add(s.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
        }
        rows.add(totalRow);
        if (data.cutShort()) {
            List<String> note = new ArrayList<>();
            note.add("Only the first parties were worked out: narrow the search for the rest.");
            rows.add(note);
        }
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("side", suppliers ? "payables" : "receivables");
        filters.put("asOf", data.asOf().toString());
        filters.put("q", needle.isEmpty() ? null : needle);
        filters.put("overdueOnly", overdueOnly);
        return exporter.export(new Export(EXPORT, suppliers ? "payables-ageing" : "receivables-ageing", suppliers ? "the payables ageing" : "the receivables ageing", header, () -> rows.size(),
                (offset, limit) -> rows.subList(Math.min(offset, rows.size()), Math.min(offset + limit, rows.size())), filters), sink);
    }

    /** Money in the file has two decimals, like the screen. */
    private static String two(String amount) {
        return new BigDecimal(amount).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static BigDecimal sum(List<Row> rows, int unused) {
        return rows.stream().map(r -> new BigDecimal(r.balance())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}

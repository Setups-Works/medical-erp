package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.party.api.PartyAreas;
import com.setupsworks.marunthagam.modules.sales.api.CustomerRouting;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Outstanding grouped by area (city), route or salesman, as on a date and by age (RPT-17). The figures are the ones of
 * {@link PartyBalancesService}, so they always equal each party's own Outstanding page. Route and salesman exist for
 * customers only.
 */
@Service
public class OutstandingAreaService {

    public static final String EXPORT = "reporting.outstanding.export";

    public enum Grouping {
        AREA, ROUTE, SALESMAN
    }

    public enum Side {
        RECEIVABLE, PAYABLE
    }

    private final PartyBalancesService balances;
    private final PartyAreas areas;
    private final CustomerRouting routing;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;

    OutstandingAreaService(PartyBalancesService balances, PartyAreas areas, CustomerRouting routing,
            ReportExporter exporter, PermissionChecker permissions) {
        this.balances = balances;
        this.areas = areas;
        this.routing = routing;
        this.exporter = exporter;
        this.permissions = permissions;
    }

    /** {@code name} is empty for parties with no area / route / salesman recorded. {@code buckets} match the labels. */
    @Schema(name = "OutstandingGroupRow")
    public record GroupRow(String name, long parties, String balance, String overdue, List<String> buckets) {
    }

    @Schema(name = "OutstandingGroups")
    public record Groups(LocalDate asOf, List<String> bucketLabels, List<GroupRow> items, String total,
            String overdue, boolean cutShort) {
    }

    @Transactional(readOnly = true)
    public Groups groups(Side side, Grouping by, LocalDate asOf) {
        if (side == Side.PAYABLE && by != Grouping.AREA) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_GROUPING_INVALID",
                    "Suppliers can be grouped by area only.");
        }
        // Checks party.outstanding.view.
        PartyBalancesService.Balances all = balances.everything(side == Side.PAYABLE, asOf);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> cities = by == Grouping.AREA ? areas.cities(tenantId) : Map.of();
        Map<UUID, CustomerRouting.Routing> routes = by == Grouping.AREA ? Map.of() : routing.all(tenantId);

        List<String> labels = all.ageing().stream().map(PartyBalancesService.Bucket::label).toList();
        Map<String, Sum> sums = new LinkedHashMap<>();
        for (PartyBalancesService.Row row : all.items()) {
            var setup = routes.get(row.id());
            String name = switch (by) {
                case AREA -> cities.get(row.id());
                case ROUTE -> setup == null ? null : setup.route();
                case SALESMAN -> setup == null ? null : setup.salesman();
            };
            // Cities are typed by hand: "Madurai" and "MADURAI" are one area.
            String shown = name == null ? "" : name;
            Sum sum = sums.computeIfAbsent(shown.toLowerCase(java.util.Locale.ROOT), k -> new Sum(shown, labels.size()));
            sum.add(row);
        }
        List<GroupRow> rows = sums.values().stream()
                .sorted(Comparator.comparing((Sum s) -> s.balance).reversed().thenComparing(s -> s.name,
                        String.CASE_INSENSITIVE_ORDER))
                .map(s -> new GroupRow(s.name, s.parties, money(s.balance), money(s.overdue),
                        java.util.Arrays.stream(s.buckets).map(OutstandingAreaService::money).toList()))
                .toList();
        return new Groups(all.asOf(), labels, rows, all.total(), all.overdue(), all.cutShort());
    }

    public long export(Side side, Grouping by, LocalDate asOf, Sink sink) {
        permissions.require(EXPORT);
        Groups g = groups(side, by, asOf);
        List<String> header = new ArrayList<>(List.of("Name", "Parties", "Outstanding", "Overdue"));
        header.addAll(g.bucketLabels());
        List<List<String>> rows = g.items().stream().map(r -> {
            List<String> cells = new ArrayList<>(List.of(r.name(), String.valueOf(r.parties()), r.balance(),
                    r.overdue()));
            cells.addAll(r.buckets());
            return cells;
        }).toList();
        return exporter.export(new Export(EXPORT, "outstanding-by-" + by.name().toLowerCase(java.util.Locale.ROOT),
                "the grouped outstanding report", header, () -> rows.size(),
                (offset, limit) -> rows.subList(Math.min(offset, rows.size()), Math.min(offset + limit, rows.size())),
                Map.of("side", side.name(), "asOf", g.asOf().toString())), sink);
    }

    private static String money(BigDecimal v) {
        return v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private static final class Sum {
        final String name;
        long parties;
        BigDecimal balance = BigDecimal.ZERO;
        BigDecimal overdue = BigDecimal.ZERO;
        final BigDecimal[] buckets;

        Sum(String name, int size) {
            this.name = name;
            this.buckets = new BigDecimal[size];
            java.util.Arrays.fill(buckets, BigDecimal.ZERO);
        }

        void add(PartyBalancesService.Row row) {
            parties++;
            balance = balance.add(new BigDecimal(row.balance()));
            overdue = overdue.add(new BigDecimal(row.overdue()));
            for (int i = 0; i < buckets.length && i < row.buckets().size(); i++) {
                buckets[i] = buckets[i].add(new BigDecimal(row.buckets().get(i)));
            }
        }
    }
}

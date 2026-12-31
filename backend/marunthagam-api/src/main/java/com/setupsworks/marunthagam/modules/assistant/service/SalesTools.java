package com.setupsworks.marunthagam.modules.assistant.service;

import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.choice;
import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.integer;
import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.number;
import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.period;
import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.schema;
import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.string;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesFinanceTotals;
import com.setupsworks.marunthagam.modules.sales.api.SalesProfit;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** AIA-05: sales figures from the sales module's read facades. */
@Configuration(proxyBeanMethods = false)
class SalesTools {

    static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    @Bean
    AssistantTool salesSummaryTool(SalesRegister register, Clock clock) {
        return new AssistantTool() {
            public String name() {
                return "get_sales_summary";
            }

            public String description() {
                return "Sales totals (bills, taxable value, GST, total) by day, week or month, optionally compared with the previous period or last year.";
            }

            public String permission() {
                return "reporting.salesregister.view";
            }

            public Map<String, Object> parameters() {
                return schema(Map.of("from", string("first day, yyyy-mm-dd"), "to", string("last day, yyyy-mm-dd"), "groupBy", string("day, week or month"),
                        "compareTo", string("none, previous_period or last_year")), List.of());
            }

            public Card run(UUID tenantId, UUID branchId, Map<String, Object> a) {
                LocalDate[] p = period(a, clock);
                String groupBy = choice(a, "groupBy", "day", List.of("day", "week", "month"));
                String compare = choice(a, "compareTo", "none", List.of("none", "previous_period", "last_year"));
                List<List<String>> rows = new ArrayList<>(rows(register, tenantId, branchId, p[0], p[1], groupBy, ""));
                if (!compare.equals("none")) {
                    long days = ChronoUnit.DAYS.between(p[0], p[1]) + 1;
                    LocalDate from = compare.equals("last_year") ? p[0].minusYears(1) : p[0].minusDays(days);
                    LocalDate to = compare.equals("last_year") ? p[1].minusYears(1) : p[0].minusDays(1);
                    rows.addAll(rows(register, tenantId, branchId, from, to, groupBy, "Before: "));
                }
                return new Card(name(), "Sales " + p[0] + " to " + p[1], List.of("Period", "Bills", "Taxable", "GST", "Total"), rows);
            }
        };
    }

    private static List<List<String>> rows(SalesRegister register, UUID tenantId, UUID branchId, LocalDate from, LocalDate to, String groupBy, String prefix) {
        var filter = new SalesRegister.Filter(branchId, from, to, null);
        var grouping = groupBy.equals("month") ? SalesRegister.Grouping.MONTH : SalesRegister.Grouping.DAY;
        var found = register.groups(tenantId, grouping, filter, 0, 400);
        // Weeks are added up from the days.
        Map<String, long[]> bills = new LinkedHashMap<>();
        Map<String, BigDecimal[]> sums = new LinkedHashMap<>();
        for (var g : found) {
            String key = groupBy.equals("week") ? week(g.key()) : g.label();
            bills.computeIfAbsent(key, k -> new long[1])[0] += g.invoices();
            BigDecimal[] s = sums.computeIfAbsent(key, k -> new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO });
            s[0] = s[0].add(g.taxable());
            s[1] = s[1].add(g.tax());
            s[2] = s[2].add(g.total());
        }
        List<List<String>> out = new ArrayList<>();
        long allBills = 0;
        BigDecimal[] all = { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO };
        for (var e : sums.entrySet()) {
            BigDecimal[] s = e.getValue();
            out.add(List.of(prefix + e.getKey(), String.valueOf(bills.get(e.getKey())[0]), money(s[0]), money(s[1]), money(s[2])));
            allBills += bills.get(e.getKey())[0];
            for (int i = 0; i < 3; i++) {
                all[i] = all[i].add(s[i]);
            }
        }
        out.add(List.of(prefix + "Total", String.valueOf(allBills), money(all[0]), money(all[1]), money(all[2])));
        return out;
    }

    private static String week(String day) {
        try {
            LocalDate d = LocalDate.parse(day);
            return d.get(IsoFields.WEEK_BASED_YEAR) + " week " + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        } catch (java.time.format.DateTimeParseException e) {
            return day;
        }
    }

    @Bean
    AssistantTool topItemsTool(SalesProfit profit, Clock clock, com.setupsworks.marunthagam.security.PermissionChecker permissions) {
        return new AssistantTool() {
            public String name() {
                return "get_top_items";
            }

            public String description() {
                return "The items that sold the most in a period, by quantity, value or margin.";
            }

            public String permission() {
                return "reporting.sales.view";
            }

            public Map<String, Object> parameters() {
                return schema(Map.of("from", string("first day"), "to", string("last day"), "by", string("qty, value or margin"), "limit", number("1 to 20")), List.of());
            }

            public Card run(UUID tenantId, UUID branchId, Map<String, Object> a) {
                LocalDate[] p = period(a, clock);
                String by = choice(a, "by", "value", List.of("qty", "value", "margin"));
                int limit = integer(a, "limit", 10, 1, 20);
                if (by.equals("margin") && !permissions.has("reporting.margin.view")) {
                    throw new BadArgument("margin figures aren't available to this person");
                }
                var rows = new ArrayList<>(profit.rows(tenantId, SalesProfit.Grouping.ITEM, new SalesProfit.Filter(branchId, p[0], p[1]), 0, 1000));
                Comparator<SalesProfit.Row> order = switch (by) {
                    case "qty" -> Comparator.comparing(SalesProfit.Row::qty);
                    case "margin" -> Comparator.comparing((SalesProfit.Row r) -> r.costedTaxable().subtract(r.cost()));
                    default -> Comparator.comparing(SalesProfit.Row::taxable);
                };
                rows.sort(order.reversed());
                boolean margin = by.equals("margin");
                var out = rows.stream().limit(limit).map(r -> {
                    List<String> line = new ArrayList<>(List.of(r.label(), r.qty().stripTrailingZeros().toPlainString(), money(r.taxable())));
                    if (margin) {
                        line.add(money(r.costedTaxable().subtract(r.cost())));
                    }
                    return (List<String>) line;
                }).toList();
                return new Card(name(), "Top items " + p[0] + " to " + p[1],
                        margin ? List.of("Item", "Quantity", "Taxable value", "Margin") : List.of("Item", "Quantity", "Taxable value"), out);
            }
        };
    }

    @Bean
    AssistantTool paymentSplitTool(SalesFinanceTotals totals, Clock clock) {
        return new AssistantTool() {
            public String name() {
                return "get_payment_mode_split";
            }

            public String description() {
                return "Sales money split by how it was paid (cash, UPI, card, credit) for a period.";
            }

            public String permission() {
                return "reporting.salesregister.view";
            }

            public Map<String, Object> parameters() {
                return schema(Map.of("from", string("first day"), "to", string("last day")), List.of());
            }

            public Card run(UUID tenantId, UUID branchId, Map<String, Object> a) {
                LocalDate[] p = period(a, clock);
                var modes = branchId == null ? totals.byPaymentMode(tenantId, p[0], p[1]) : totals.byPaymentMode(tenantId, branchId, p[0], p[1]);
                return new Card(name(), "Payments " + p[0] + " to " + p[1], List.of("Paid by", "Bills", "Total"),
                        modes.stream().map(m -> List.of(m.paymentMode() == null ? "Other" : m.paymentMode(), String.valueOf(m.invoices()), money(m.total()))).toList());
            }
        };
    }
}

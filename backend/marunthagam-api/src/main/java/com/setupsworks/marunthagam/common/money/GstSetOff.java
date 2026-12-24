package com.setupsworks.marunthagam.common.money;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure input-tax-credit set-off: what of the output tax is left to pay in cash after the credit is used in the order
 * the rules give. The order is data ({@link Rule}, table gst_credit_utilisation), never code. Where one step lets a
 * credit head pay several liabilities ("any order and in any proportion", rule 88A) it first fills what each head
 * cannot cover with its own credit, so no credit is stranded.
 */
public final class GstSetOff {

    public enum Head { IGST, CGST, SGST, CESS }

    public record Rule(int step, Head credit, Head liability) {
    }

    private GstSetOff() {
    }

    /** The tax still to pay, all heads together; never negative. */
    public static BigDecimal payable(Map<Head, BigDecimal> output, Map<Head, BigDecimal> input, List<Rule> rules) {
        Map<Head, BigDecimal> due = amounts(output);
        Map<Head, BigDecimal> credit = amounts(input);
        Map<Integer, Map<Head, List<Rule>>> steps = new LinkedHashMap<>();
        rules.stream().sorted(Comparator.comparingInt(Rule::step).thenComparing(Rule::credit).thenComparing(Rule::liability))
                .forEach(r -> steps.computeIfAbsent(r.step(), k -> new LinkedHashMap<>())
                        .computeIfAbsent(r.credit(), k -> new java.util.ArrayList<>()).add(r));
        for (var step : steps.values()) {
            step.forEach((from, targets) -> {
                for (Rule r : targets) {
                    BigDecimal shortfall = due.get(r.liability()).subtract(credit.get(r.liability())).max(BigDecimal.ZERO);
                    use(due, credit, from, r.liability(), shortfall);
                }
                for (Rule r : targets) {
                    use(due, credit, from, r.liability(), due.get(r.liability()));
                }
            });
        }
        return due.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static void use(Map<Head, BigDecimal> due, Map<Head, BigDecimal> credit, Head from, Head to, BigDecimal want) {
        BigDecimal used = want.min(credit.get(from)).min(due.get(to));
        due.put(to, due.get(to).subtract(used));
        credit.put(from, credit.get(from).subtract(used));
    }

    private static Map<Head, BigDecimal> amounts(Map<Head, BigDecimal> given) {
        Map<Head, BigDecimal> out = new EnumMap<>(Head.class);
        for (Head h : Head.values()) {
            out.put(h, given.getOrDefault(h, BigDecimal.ZERO).max(BigDecimal.ZERO));
        }
        return out;
    }
}

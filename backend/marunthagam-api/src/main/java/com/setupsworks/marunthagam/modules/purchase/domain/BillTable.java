package com.setupsworks.marunthagam.modules.purchase.domain;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turning a distributor's bill into rows of cells and fields (PUR-21). The PDF half mirrors the browser's
 * {@code apps/web/src/features/purchase/pdfTable.ts}; keep the two the same. Pure: nothing is calculated.
 */
public final class BillTable {

    /** A run of text and where it sits on the page; {@code y} grows down the page. */
    public record Text(String str, float x, float y, float width) {
    }

    private static final float LINE_TOLERANCE = 3f;
    private static final float GAP_CHARS = 1.6f;
    private static final List<String> HEADING_WORDS = List.of("item", "product", "description", "batch", "exp",
            "expiry", "qty", "quantity", "free", "rate", "ptr", "mrp", "disc", "discount", "code", "hsn", "amount",
            "mfg", "pack");
    private static final Pattern EXPIRY = Pattern.compile("^(0?[1-9]|1[0-2])[/-](\\d{2}|\\d{4})$");
    private static final List<DateTimeFormatter> DATES = List.of(date("uuuu-MM-dd"), date("d/M/uuuu"),
            date("d-M-uuuu"));

    private BillTable() {
    }

    /** Items on one line read left to right; a gap wider than a few characters starts a new cell. */
    public static List<List<String>> rows(List<Text> items) {
        List<List<Text>> lines = new ArrayList<>();
        items.stream().filter(i -> !i.str().isBlank())
                .sorted(Comparator.comparingDouble(Text::y).thenComparingDouble(Text::x)).forEach(item -> lines
                        .stream().filter(l -> Math.abs(l.get(0).y() - item.y()) <= LINE_TOLERANCE).findFirst()
                        .ifPresentOrElse(l -> l.add(item), () -> lines.add(new ArrayList<>(List.of(item)))));
        List<List<String>> out = new ArrayList<>();
        for (List<Text> line : lines) {
            line.sort(Comparator.comparingDouble(Text::x));
            List<String> cells = new ArrayList<>();
            float end = -Float.MAX_VALUE;
            for (Text t : line) {
                float charWidth = t.str().isEmpty() ? 0 : t.width() / t.str().length();
                if (!cells.isEmpty() && t.x() - end <= GAP_CHARS * charWidth) {
                    cells.set(cells.size() - 1, cells.get(cells.size() - 1) + " " + t.str().trim());
                } else {
                    cells.add(t.str().trim());
                }
                end = t.x() + t.width();
            }
            out.add(cells);
        }
        return out;
    }

    /** The heading row and the item rows under it, or an empty list when there is no table. */
    public static List<List<String>> table(List<List<String>> rows) {
        int at = -1;
        for (int i = 0; i < rows.size() && at < 0; i++) {
            if (rows.get(i).stream().filter(c -> HEADING_WORDS.stream().anyMatch(normal(c)::contains)).count() >= 3) {
                at = i;
            }
        }
        if (at < 0) {
            return List.of();
        }
        List<String> head = rows.get(at);
        int least = Math.max(3, (int) Math.ceil(head.size() * 0.6));
        List<List<String>> out = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();
        out.add(head.stream().map(h -> {
            int n = seen.merge(h, 1, Integer::sum);
            return n == 1 ? h : h + " (" + n + ")";
        }).toList());
        for (List<String> r : rows.subList(at + 1, rows.size())) {
            if (r.size() >= least && r.size() <= head.size() + 2) {
                List<String> padded = new ArrayList<>(r);
                while (padded.size() < head.size()) {
                    padded.add("");
                }
                out.add(padded);
            }
        }
        return out.size() > 1 ? out : List.of();
    }

    /** The rows as field to text, using the supplier's saved column names (the first row is the heading). */
    public static List<Map<String, String>> map(List<List<String>> table, Map<String, String> columns) {
        List<String> head = table.get(0);
        List<Map<String, String>> out = new ArrayList<>();
        for (List<String> cells : table.subList(1, table.size())) {
            Map<String, String> line = new LinkedHashMap<>();
            columns.forEach((field, header) -> {
                int i = head.indexOf(header);
                line.put(field, i < 0 || i >= cells.size() ? "" : cells.get(i).trim());
            });
            out.add(line);
        }
        return out;
    }

    /** MM/YY, MM/YYYY or MM-YYYY as the entry form wants it (MM/YYYY); anything else is left as it is. */
    public static String expiry(String text) {
        Matcher m = EXPIRY.matcher(text == null ? "" : text.trim());
        if (!m.matches()) {
            return text == null ? "" : text.trim();
        }
        String year = m.group(2).length() == 2 ? "20" + m.group(2) : m.group(2);
        return (m.group(1).length() == 1 ? "0" : "") + m.group(1) + "/" + year;
    }

    /** A bill date written day first (as in India) or year first; null when it can't be read. */
    public static LocalDate billDate(String text) {
        for (DateTimeFormatter f : DATES) {
            try {
                return LocalDate.parse(text == null ? "" : text.trim(), f);
            } catch (DateTimeParseException e) {
                // The next way of writing it.
            }
        }
        return null;
    }

    private static DateTimeFormatter date(String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    }

    private static String normal(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}

package com.setupsworks.marunthagam.modules.integrations.seed;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * Reads the seed CSV (CAT-10). The header is {@code name, composition, dosage_form, manufacturer, pack_type,
 * pack_quantity, packaging, mrp}; a few common spellings are accepted (price for mrp, manufacturer_name for
 * manufacturer, pack_size_label for packaging, short_composition1 + short_composition2 for composition) and a row
 * marked discontinued is left out. A row without a name, or with a negative price or a pack quantity of zero or less, is
 * skipped and counted, never loaded half-way. The id is a hash of name + manufacturer + packaging, so reloading the
 * same file gives the same ids.
 */
public final class MedicineSeedParser {

    public record Row(String id, String name, String composition, String dosageForm, String manufacturer,
            String packType, BigDecimal packQuantity, String packaging, BigDecimal mrp) {
    }

    public record Result(List<Row> rows, int skipped) {
    }

    private MedicineSeedParser() {
    }

    public static Result parse(Reader reader) throws IOException {
        List<Row> rows = new ArrayList<>();
        Map<String, Boolean> seen = new LinkedHashMap<>();
        int skipped = 0;
        try (CSVParser csv = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setIgnoreEmptyLines(true)
                .setTrim(true).get().parse(reader)) {
            Map<String, Integer> header = new LinkedHashMap<>();
            csv.getHeaderMap().forEach((k, v) -> header.put(k.trim().toLowerCase(Locale.ROOT).replace('﻿', ' ').trim(), v));
            for (CSVRecord r : csv) {
                if (truthy(get(r, header, "is_discontinued", "discontinued"))) {
                    continue;
                }
                Row row = row(r, header);
                if (row == null) {
                    skipped++;
                } else if (seen.putIfAbsent(row.id(), true) == null) {
                    rows.add(row);
                }
            }
        }
        return new Result(List.copyOf(rows), skipped);
    }

    private static Row row(CSVRecord r, Map<String, Integer> h) {
        String name = clip(get(r, h, "name"), 200);
        if (name == null) {
            return null;
        }
        String composition = get(r, h, "composition");
        if (composition == null) {
            String a = get(r, h, "short_composition1");
            String b = get(r, h, "short_composition2");
            composition = a == null ? b : b == null ? a : a + " + " + b;
        }
        BigDecimal mrp = number(get(r, h, "mrp", "price"));
        BigDecimal qty = number(get(r, h, "pack_quantity"));
        if ((mrp != null && mrp.signum() < 0) || (qty != null && qty.signum() <= 0)) {
            return null;
        }
        String manufacturer = clip(get(r, h, "manufacturer", "manufacturer_name"), 200);
        String packaging = clip(get(r, h, "packaging", "pack_size_label"), 120);
        return new Row(id(name, manufacturer, packaging), name, clip(composition, 500),
                clip(get(r, h, "dosage_form"), 60), manufacturer, clip(get(r, h, "pack_type", "type"), 40), qty,
                packaging, mrp);
    }

    static String id(String name, String manufacturer, String packaging) {
        try {
            String key = (name + "|" + (manufacturer == null ? "" : manufacturer) + "|" + (packaging == null ? "" : packaging))
                    .toLowerCase(Locale.ROOT);
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return "SEED" + HexFormat.of().withUpperCase().formatHex(hash, 0, 6);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String get(CSVRecord r, Map<String, Integer> h, String... names) {
        for (String n : names) {
            Integer i = h.get(n);
            if (i != null && i < r.size()) {
                String v = r.get(i).trim();
                if (!v.isEmpty() && v.chars().noneMatch(Character::isISOControl)) {
                    return v;
                }
            }
        }
        return null;
    }

    private static String clip(String s, int max) {
        return s == null ? null : s.length() > max ? s.substring(0, max) : s;
    }

    private static boolean truthy(String s) {
        return s != null && (s.equalsIgnoreCase("true") || s.equals("1") || s.equalsIgnoreCase("yes"));
    }

    private static BigDecimal number(String s) {
        if (s == null) {
            return null;
        }
        try {
            return new BigDecimal(s.replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}

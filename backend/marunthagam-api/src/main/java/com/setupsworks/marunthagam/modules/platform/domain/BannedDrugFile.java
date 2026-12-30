package com.setupsworks.marunthagam.modules.platform.domain;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Banned drug notices (section 26A) as a CSV: composition (the salts joined by +), notification number and date, and an
 * optional name. CDSCO publishes the list as documents, not as data, so staff type it into this shape (R-28).
 */
public final class BannedDrugFile {

    private static final Map<String, List<String>> ALIASES = Map.of(
            "composition", List.of("composition", "salts", "drug", "drugname", "nameofdrug", "fdc"),
            "notificationno", List.of("notificationno", "notification", "gazetteno", "referenceno", "sono", "gsrno"),
            "notificationdate", List.of("notificationdate", "gazettedate", "date"),
            "name", List.of("name", "title"));
    private static final List<String> REQUIRED = List.of("composition", "notificationno", "notificationdate");
    private static final int MAX_TITLE = 200;
    private static final int MAX_COMPOSITION = 500;
    private static final int MAX_REFERENCE = 100;
    private static final DateTimeFormatter INDIAN = DateTimeFormatter.ofPattern("d-M-uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    public record Row(UUID id, String title, String composition, String referenceNo, LocalDate notifiedOn) {
    }

    public record Result(List<Row> rows, ReferenceFile.Report report) {
    }

    private BannedDrugFile() {
    }

    public static Result parse(CsvReader csv, LocalDate today) {
        List<String> header = csv.next();
        if (header == null) {
            throw new ReferenceFile.MissingColumns(REQUIRED);
        }
        Map<String, Integer> cols = ReferenceFile.columns(header, ALIASES, REQUIRED);
        ReferenceFile.Report report = new ReferenceFile.Report();
        Map<UUID, Row> rows = new LinkedHashMap<>();
        for (List<String> row = csv.next(); row != null; row = csv.next()) {
            report.read();
            int line = csv.line();
            String composition = clean(ReferenceFile.cell(row, cols, "composition"));
            String reference = clean(ReferenceFile.cell(row, cols, "notificationno"));
            LocalDate date = date(ReferenceFile.cell(row, cols, "notificationdate"));
            if (composition.length() > MAX_COMPOSITION || !namesASalt(composition)) {
                report.skip(line, "Composition names no salt or is longer than " + MAX_COMPOSITION + " characters");
            } else if (reference.isEmpty() || reference.length() > MAX_REFERENCE) {
                report.skip(line, "Notification number is empty or longer than " + MAX_REFERENCE + " characters");
            } else if (date == null || date.isAfter(today)) {
                report.skip(line, "Notification date is not a past date (yyyy-mm-dd or dd-mm-yyyy)");
            } else {
                String name = clean(ReferenceFile.cell(row, cols, "name"));
                UUID id = UUID.nameUUIDFromBytes((reference + "|" + composition).toLowerCase(Locale.ROOT)
                        .getBytes(StandardCharsets.UTF_8));
                if (rows.putIfAbsent(id, new Row(id, ReferenceFile.cap(name.isEmpty() ? composition : name, MAX_TITLE),
                        composition, reference, date)) != null) {
                    report.skip(line, "The same notice is already in the file");
                }
            }
        }
        return new Result(List.copyOf(rows.values()), report);
    }

    /** A word of four letters outside brackets that is not a unit: without one there is nothing to compare. */
    private static boolean namesASalt(String composition) {
        return composition.toLowerCase(Locale.ROOT).replaceAll("\\([^)]*\\)|\\bunits?\\b|\\bwith\\b", " ")
                .matches(".*[a-z]{4}.*");
    }

    private static String clean(String value) {
        return value.replaceAll("\\p{Cntrl}+", " ").trim();
    }

    private static LocalDate date(String text) {
        try {
            return text.matches("\\d{4}-\\d{2}-\\d{2}") ? LocalDate.parse(text)
                    : LocalDate.parse(text.replaceAll("[/.]", "-"), INDIAN);
        } catch (DateTimeException e) {
            return null;
        }
    }
}

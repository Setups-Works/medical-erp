package com.setupsworks.marunthagam.modules.imports.domain;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/**
 * The error-rows file a person downloads, fixes and uploads again: the original columns, in the template's order, plus
 * a final {@code error} column. A cell that starts with {@code =}, {@code +}, {@code -} or {@code @} (or a tab or
 * carriage return) is written with a leading single quote, so opening the file in Excel can never run it as a formula
 * (OWASP "CSV injection"). The same rule applies to the error text, which can repeat a value from the file.
 */
public final class ErrorCsv {

    private static final String FORMULA_STARTS = "=+-@\t\r";

    private ErrorCsv() {
    }

    /** One line per error row: {@code values} by column key, {@code error} the messages joined. */
    public record Line(Map<String, String> values, String error) {
    }

    public static String build(List<String> keys, List<String> labels, List<Line> lines) {
        StringWriter out = new StringWriter();
        try (CSVPrinter printer = new CSVPrinter(out, CSVFormat.DEFAULT.builder().setRecordSeparator("\r\n").get())) {
            List<String> header = new ArrayList<>(labels);
            header.add("error");
            printer.printRecord(header);
            for (Line line : lines) {
                List<String> cells = new ArrayList<>();
                for (String key : keys) {
                    cells.add(safe(line.values().get(key)));
                }
                cells.add(safe(line.error()));
                printer.printRecord(cells);
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e); // a StringWriter doesn't fail
        }
        return out.toString();
    }

    /** Public for the template and tests: neutralises a leading formula character. */
    public static String safe(String cell) {
        if (cell == null || cell.isEmpty()) {
            return "";
        }
        return FORMULA_STARTS.indexOf(cell.charAt(0)) >= 0 ? "'" + cell : cell;
    }
}

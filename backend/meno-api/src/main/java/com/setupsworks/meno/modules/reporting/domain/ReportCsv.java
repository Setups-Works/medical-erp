package com.setupsworks.meno.modules.reporting.domain;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/**
 * Writes a report export file: UTF-8 with a byte-order mark (so Excel opens accented and Hindi names correctly),
 * RFC 4180 quoting, CRLF between lines. One writer for every report (RPT-16), so every export behaves the same.
 *
 * <p>CSV-injection safety (OWASP): a text cell that starts with {@code =}, {@code +}, {@code -} or {@code @}, or with
 * a tab or carriage return, gets a leading apostrophe so Excel shows it as text instead of running it as a formula.
 * A plain decimal number such as {@code -12.5000} is left alone, because a negative amount is not a formula.
 */
public final class ReportCsv implements Closeable {

    /** The byte-order mark as a character; written once, before the header. */
    public static final char BOM = '﻿';
    private static final String FORMULA_STARTS = "=+-@\t\r";
    private static final Pattern PLAIN_NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?");

    private final CSVPrinter printer;

    /** Writes the BOM and the header line. {@link #close()} flushes but leaves {@code out} to the caller. */
    public ReportCsv(OutputStream out, List<String> header) throws IOException {
        OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        writer.write(BOM);
        this.printer = new CSVPrinter(writer, CSVFormat.DEFAULT.builder().setRecordSeparator("\r\n").get());
        printer.printRecord(header.stream().map(ReportCsv::safe).toList());
    }

    /** One data row; a null cell is an empty cell. */
    public void row(List<String> cells) throws IOException {
        printer.printRecord(cells.stream().map(ReportCsv::safe).toList());
    }

    @Override
    public void close() throws IOException {
        printer.flush();
    }

    /** Neutralises a leading formula character; null becomes an empty cell. */
    public static String safe(String cell) {
        if (cell == null || cell.isEmpty()) {
            return "";
        }
        if (FORMULA_STARTS.indexOf(cell.charAt(0)) >= 0 && !PLAIN_NUMBER.matcher(cell).matches()) {
            return "'" + cell;
        }
        return cell;
    }
}

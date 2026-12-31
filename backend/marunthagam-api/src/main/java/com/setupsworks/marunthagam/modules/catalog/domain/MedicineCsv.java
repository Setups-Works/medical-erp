package com.setupsworks.marunthagam.modules.catalog.domain;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/**
 * Writes the Medicine export file: UTF-8 with a byte-order mark (so Excel opens "Paracetamol" and Hindi / accented
 * names correctly instead of guessing a legacy code page), RFC 4180 quoting (commas, quotes and line breaks inside a
 * cell), CRLF between lines.
 *
 * <p>CSV-injection safety (OWASP): a cell that starts with {@code =}, {@code +}, {@code -} or {@code @}, or with a
 * tab or carriage return, gets a leading apostrophe so Excel shows it as text instead of running it as a formula.
 * The same rule as the import's error file (kept here because modules may not use each other's domain classes).
 */
public final class MedicineCsv implements MedicineFile {

    /** The byte-order mark as a character; written once, before the header. */
    public static final char BOM = '﻿';
    private static final String FORMULA_STARTS = "=+-@\t\r";

    private final CSVPrinter printer;

    /** Writes the BOM and the header line to {@code out}. {@link #close()} flushes but leaves {@code out} to the caller. */
    public MedicineCsv(OutputStream out, List<String> header) throws IOException {
        OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        writer.write(BOM);
        this.printer = new CSVPrinter(writer,
                CSVFormat.DEFAULT.builder().setRecordSeparator("\r\n").get());
        printer.printRecord(header.stream().map(MedicineCsv::safe).toList());
    }

    /** One medicine; a null cell is an empty cell. */
    @Override
    public void row(List<String> cells) throws IOException {
        printer.printRecord(cells.stream().map(MedicineCsv::safe).toList());
    }

    @Override
    public void finish() throws IOException {
        printer.flush();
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
        return FORMULA_STARTS.indexOf(cell.charAt(0)) >= 0 ? "'" + cell : cell;
    }
}

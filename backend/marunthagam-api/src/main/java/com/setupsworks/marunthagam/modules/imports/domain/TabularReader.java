package com.setupsworks.marunthagam.modules.imports.domain;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.files.api.FileKind;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.dhatim.fastexcel.reader.Sheet;
import org.springframework.http.HttpStatus;

/**
 * Reads the first sheet of an xlsx, or a UTF-8 CSV, into text cells. Pure: no database, no Spring. The caller has
 * already checked from the bytes that the file is really a CSV or xlsx ({@code FileSniffer}).
 *
 * <p>Row numbers are the line numbers a person sees in Excel (the header is row 1). The header is the first row that
 * isn't empty. Empty rows are skipped and counted; more than {@code maxDataRows} data rows stops the read with
 * IMPORTS_TOO_MANY_ROWS (so a huge file is never read to the end). Every cell comes back as trimmed text.
 */
public final class TabularReader {

    public record SheetRow(int rowNumber, List<String> cells) {
    }

    /** {@code blankRows}: empty rows between the header and the last data row that were skipped. */
    public record Table(List<String> header, List<SheetRow> rows, int blankRows) {
    }

    private TabularReader() {
    }

    public static Table read(byte[] bytes, FileKind kind, int maxDataRows) {
        try {
            return kind == FileKind.XLSX ? readXlsx(bytes, maxDataRows) : readCsv(bytes, maxDataRows);
        } catch (MarunthagamException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw unreadable();
        }
    }

    private static Table readCsv(byte[] bytes, int maxDataRows) throws IOException {
        int start = bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB
                && (bytes[2] & 0xFF) == 0xBF ? 3 : 0;
        CSVFormat format = CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(false).setIgnoreSurroundingSpaces(false)
                .get();
        Builder out = new Builder(maxDataRows);
        try (CSVParser parser = format.parse(new InputStreamReader(
                new ByteArrayInputStream(bytes, start, bytes.length - start), StandardCharsets.UTF_8))) {
            Iterator<CSVRecord> it = parser.iterator();
            while (it.hasNext()) {
                CSVRecord record = it.next();
                List<String> cells = new ArrayList<>(record.size());
                record.forEach(c -> cells.add(c == null ? "" : c.trim()));
                out.add((int) record.getRecordNumber(), cells);
            }
        }
        return out.build();
    }

    private static Table readXlsx(byte[] bytes, int maxDataRows) throws IOException {
        Builder out = new Builder(maxDataRows);
        try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = workbook.getFirstSheet();
            try (Stream<Row> rows = sheet.openStream()) {
                Iterator<Row> it = rows.iterator();
                while (it.hasNext()) {
                    Row row = it.next();
                    List<String> cells = new ArrayList<>(row.getCellCount());
                    for (int i = 0; i < row.getCellCount(); i++) {
                        Cell cell = row.getCell(i);
                        cells.add(cell == null || cell.getText() == null ? "" : cell.getText().trim());
                    }
                    out.add(row.getRowNum(), cells);
                }
            }
        }
        return out.build();
    }

    private static MarunthagamException unreadable() {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "IMPORTS_FILE_UNREADABLE",
                "We couldn't read this file. Save it again as CSV (UTF-8) or Excel .xlsx and try again.");
    }

    /** Collects rows: first non-empty row = header, empty rows skipped, row limit enforced as it goes. */
    private static final class Builder {
        private final int maxDataRows;
        private List<String> header;
        private final List<SheetRow> rows = new ArrayList<>();
        private int blank;

        Builder(int maxDataRows) {
            this.maxDataRows = maxDataRows;
        }

        void add(int rowNumber, List<String> cells) {
            boolean empty = cells.stream().allMatch(String::isEmpty);
            if (header == null) {
                if (!empty) {
                    header = cells;
                }
                return;
            }
            if (empty) {
                blank++;
                return;
            }
            if (rows.size() >= maxDataRows) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IMPORTS_TOO_MANY_ROWS",
                        "This file has more than " + maxDataRows + " rows. Split it into smaller files.");
            }
            rows.add(new SheetRow(rowNumber, cells));
        }

        Table build() {
            if (header == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IMPORTS_FILE_EMPTY",
                        "This file has no header row. The first row must have the column names.");
            }
            return new Table(header, List.copyOf(rows), blank);
        }
    }
}

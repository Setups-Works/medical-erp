package com.setupsworks.marunthagam.modules.reporting.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Turns the CSV every export source writes into the other formats (RPT-11) and stamps each file with who took it and when (SEC-11 watermark). Excel: one sheet per table, header in bold, plain numbers as
 * numbers, an "About" sheet with the watermark (and the document properties' creator). PDF: landscape A4, a table that fits the page, the watermark in every page's footer; standard fonts, so text outside
 * Latin prints as "?". CSV: the watermark is the last line.
 */
final class ExportFormats {

    private static final Pattern NUMBER = Pattern.compile("-?\\d{1,14}(\\.\\d{1,6})?");
    private static final String WATERMARK_TITLE = "Exported";

    private ExportFormats() {
    }

    /** Reads the CSV (BOM allowed) into rows, the header first. */
    static List<List<String>> parse(byte[] csv) {
        try (CSVParser parser = CSVParser.parse(new InputStreamReader(new ByteArrayInputStream(csv), StandardCharsets.UTF_8), CSVFormat.DEFAULT)) {
            List<List<String>> rows = new ArrayList<>();
            for (CSVRecord r : parser) {
                List<String> cells = new ArrayList<>(r.size());
                for (int i = 0; i < r.size(); i++) {
                    String c = r.get(i);
                    cells.add(rows.isEmpty() && i == 0 && c.startsWith("\uFEFF") ? c.substring(1) : c);
                }
                rows.add(cells);
            }
            return rows;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The CSV with the watermark as its last line (a quoted single cell, so a reader sees one more row, not a broken file). */
    static byte[] csv(byte[] csv, String watermark) {
        String line = "\r\n\"" + watermark.replace("\"", "\"\"") + "\"\r\n";
        byte[] tail = line.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[csv.length + tail.length];
        System.arraycopy(csv, 0, out, 0, csv.length);
        System.arraycopy(tail, 0, out, csv.length, tail.length);
        return out;
    }

    /** One sheet per entry (sheet names are cut to Excel's 31 characters and made unique), then the "About" sheet. */
    static byte[] xlsx(Map<String, List<List<String>>> sheets, String watermark, String author) {
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle bold = book.createCellStyle();
            Font font = book.createFont();
            font.setBold(true);
            bold.setFont(font);
            java.util.Set<String> used = new java.util.HashSet<>();
            for (var e : sheets.entrySet()) {
                Sheet sheet = book.createSheet(sheetName(e.getKey(), used));
                int r = 0;
                for (List<String> cells : e.getValue()) {
                    Row row = sheet.createRow(r);
                    for (int c = 0; c < cells.size(); c++) {
                        Cell cell = row.createCell(c);
                        String v = cells.get(c);
                        if (r > 0 && v != null && NUMBER.matcher(v).matches()) {
                            cell.setCellValue(Double.parseDouble(v));
                        } else {
                            cell.setCellValue(v == null ? "" : v);
                            if (r == 0) {
                                cell.setCellStyle(bold);
                            }
                        }
                    }
                    r++;
                }
            }
            Sheet about = book.createSheet(sheetName("About", used));
            about.createRow(0).createCell(0).setCellValue(WATERMARK_TITLE);
            about.createRow(1).createCell(0).setCellValue(watermark);
            book.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String sheetName(String wanted, java.util.Set<String> used) {
        String base = wanted.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
        base = base.isEmpty() ? "Sheet" : base.substring(0, Math.min(base.length(), 28));
        String name = base;
        for (int i = 2; !used.add(name.toLowerCase(java.util.Locale.ROOT)); i++) {
            name = base + " " + i;
        }
        return name;
    }

    private static final float MARGIN = 28;
    private static final float ROW = 11;
    private static final float SIZE = 7;

    /** A landscape A4 table: equal columns, long text cut to fit, header repeated on every page, the watermark and page number in the footer. */
    static byte[] pdf(String title, List<List<String>> table, String watermark) {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font plain = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDRectangle size = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
            int cols = Math.max(1, table.isEmpty() ? 1 : table.get(0).size());
            float colWidth = (size.getWidth() - 2 * MARGIN) / cols;
            int fit = Math.max(3, (int) (colWidth / (SIZE * 0.5f)) - 1);
            int perPage = (int) ((size.getHeight() - 2 * MARGIN - 40) / ROW);
            int total = Math.max(1, (int) Math.ceil((table.size() - 1) / (double) perPage));
            int next = 1;
            for (int page = 1; page <= total; page++) {
                PDPage p = new PDPage(size);
                doc.addPage(p);
                try (PDPageContentStream cs = new PDPageContentStream(doc, p)) {
                    float y = size.getHeight() - MARGIN;
                    text(cs, bold, 10, MARGIN, y, title);
                    y -= 22;
                    if (!table.isEmpty()) {
                        row(cs, bold, table.get(0), MARGIN, y, colWidth, fit);
                        y -= ROW;
                    }
                    for (int n = 0; n < perPage && next < table.size(); n++, next++) {
                        row(cs, plain, table.get(next), MARGIN, y, colWidth, fit);
                        y -= ROW;
                    }
                    text(cs, plain, 6, MARGIN, MARGIN - 12, watermark + "   Page " + page + " of " + total);
                }
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void row(PDPageContentStream cs, PDType1Font font, List<String> cells, float x, float y, float colWidth, int fit) throws IOException {
        for (int c = 0; c < cells.size(); c++) {
            String v = cells.get(c) == null ? "" : cells.get(c);
            text(cs, font, SIZE, x + c * colWidth, y, v.length() > fit ? v.substring(0, fit - 2) + ".." : v);
        }
    }

    private static void text(PDPageContentStream cs, PDType1Font font, float size, float x, float y, String value) throws IOException {
        StringBuilder safe = new StringBuilder();
        for (char ch : value.toCharArray()) {
            safe.append(ch >= 0x20 && ch <= 0xFF && ch != 0x7F ? ch : '?');
        }
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(safe.toString());
        cs.endText();
    }
}

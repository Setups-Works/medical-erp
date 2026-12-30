package com.setupsworks.marunthagam.modules.catalog.domain;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * Writes the Medicine export as an Excel workbook: one sheet, a bold header row that stays in view, one row per
 * medicine. Every cell is text, so Excel never drops the zeros of a code or turns one into 3.0E+7, and never runs a
 * value that starts with {@code =} (so no apostrophe is added, unlike {@link MedicineCsv}).
 *
 * <p>Only the last {@value #ROWS_IN_MEMORY} rows are kept in memory; the rest wait in a temporary file that is removed
 * on {@link #close()}. A workbook is a ZIP, so the file is sent when it is closed.
 */
public final class MedicineXlsx implements MedicineFile {

    private static final int ROWS_IN_MEMORY = 100;
    private static final int COLUMN_CHARS = 20;
    private static final int NAME_CHARS = 40;
    /** Excel's own limit for the text of one cell. */
    private static final int CELL_MAX = 32_767;

    private final OutputStream out;
    private final SXSSFWorkbook book = new SXSSFWorkbook(ROWS_IN_MEMORY);
    private final SXSSFSheet sheet = book.createSheet("Medicines");
    private int next;

    public MedicineXlsx(OutputStream out, List<String> header) {
        this.out = out;
        CellStyle bold = book.createCellStyle();
        Font font = book.createFont();
        font.setBold(true);
        bold.setFont(font);
        for (int c = 0; c < header.size(); c++) {
            sheet.setColumnWidth(c, (c == 0 ? NAME_CHARS : COLUMN_CHARS) * 256);
        }
        sheet.createFreezePane(0, 1);
        write(header, bold);
    }

    @Override
    public void row(List<String> cells) {
        write(cells, null);
    }

    private void write(List<String> cells, CellStyle style) {
        Row row = sheet.createRow(next++);
        for (int c = 0; c < cells.size(); c++) {
            String v = cells.get(c);
            if (v == null || v.isEmpty()) {
                continue;
            }
            var cell = row.createCell(c);
            cell.setCellValue(v.length() > CELL_MAX ? v.substring(0, CELL_MAX) : v);
            if (style != null) {
                cell.setCellStyle(style);
            }
        }
    }

    @Override
    public void finish() throws IOException {
        book.write(out);
        out.flush();
    }

    @Override
    public void close() throws IOException {
        book.close();
    }
}

package com.setupsworks.marunthagam.modules.reporting.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Draws an account statement as a plain A4 PDF (PTY-13): business, party, period, opening balance, one line per ledger
 * entry with the running balance, totals and the closing balance. Standard fonts only, so text is limited to Latin
 * characters; anything else is printed as "?" rather than failing the whole statement.
 */
final class StatementPdf {

    record Line(LocalDate date, String document, String debit, String credit, String balance) {
    }

    record Data(String business, String businessLine, String partyKind, String partyName, String partyLine,
            LocalDate from, LocalDate to, String opening, List<Line> lines, String totalDebit, String totalCredit,
            String closing, String currency, LocalDate generatedOn, String debitHeading, String creditHeading) {
    }

    private static final float MARGIN = 40;
    private static final float ROW = 14;
    private static final float[] COLS = { 40, 110, 290, 370, 450 }; // date, document, debit, credit, balance (right edges after)

    private StatementPdf() {
    }

    static byte[] render(Data d) {
        try (PDDocument doc = new PDDocument()) {
            PDType1Font plain = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDRectangle size = PDRectangle.A4;
            Page page = new Page(doc, size, plain, bold);
            float y = size.getHeight() - MARGIN;
            y = page.text(bold, 14, MARGIN, y, d.business());
            if (d.businessLine() != null && !d.businessLine().isBlank()) {
                y = page.text(plain, 9, MARGIN, y - 2, d.businessLine());
            }
            y -= 10;
            y = page.text(bold, 12, MARGIN, y, "Statement of account");
            y = page.text(plain, 10, MARGIN, y - 2, d.partyKind() + ": " + d.partyName());
            if (d.partyLine() != null && !d.partyLine().isBlank()) {
                y = page.text(plain, 9, MARGIN, y - 1, d.partyLine());
            }
            y = page.text(plain, 10, MARGIN, y - 1, "Period: " + period(d.from(), d.to()));
            y = page.text(plain, 10, MARGIN, y - 1, "Opening balance: " + d.currency() + " " + d.opening());
            y -= 12;
            y = header(page, bold, y, d);
            for (Line l : d.lines()) {
                if (y < MARGIN + 60) {
                    page = page.next();
                    y = size.getHeight() - MARGIN;
                    y = header(page, bold, y, d);
                }
                page.text(plain, 9, COLS[0], y, l.date().toString());
                page.text(plain, 9, COLS[1], y, clip(l.document(), 32));
                page.right(plain, 9, COLS[3] - 6, y, l.debit());
                page.right(plain, 9, COLS[4] - 6, y, l.credit());
                page.right(plain, 9, size.getWidth() - MARGIN, y, l.balance());
                y -= ROW;
            }
            if (y < MARGIN + 70) {
                page = page.next();
                y = size.getHeight() - MARGIN;
            }
            y -= 6;
            page.text(bold, 9, COLS[1], y, "Totals");
            page.right(bold, 9, COLS[3] - 6, y, d.totalDebit());
            page.right(bold, 9, COLS[4] - 6, y, d.totalCredit());
            y -= ROW + 4;
            y = page.text(bold, 11, MARGIN, y, "Closing balance: " + d.currency() + " " + d.closing());
            page.text(plain, 8, MARGIN, y - 10, "Generated on " + d.generatedOn() + ". Please check this statement and tell us of any difference.");
            page.close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static float header(Page page, PDType1Font bold, float y, Data d) throws IOException {
        page.text(bold, 9, COLS[0], y, "Date");
        page.text(bold, 9, COLS[1], y, "Document");
        page.right(bold, 9, COLS[3] - 6, y, d.debitHeading());
        page.right(bold, 9, COLS[4] - 6, y, d.creditHeading());
        page.right(bold, 9, PDRectangle.A4.getWidth() - MARGIN, y, "Balance");
        return y - ROW;
    }

    static String period(LocalDate from, LocalDate to) {
        if (from == null && to == null) {
            return "all dates";
        }
        return (from == null ? "start" : from.toString()) + " to " + (to == null ? "today" : to.toString());
    }

    private static String clip(String s, int n) {
        return s == null ? "" : s.length() <= n ? s : s.substring(0, n - 1) + "~";
    }

    /** Only what the standard Helvetica encoding can draw; everything else becomes "?". */
    static String safe(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            b.append(c >= 32 && c <= 126 ? c : c == '\u00a0' ? ' ' : '?');
        }
        return b.toString();
    }

    /** One page being drawn; opens the next one on demand and closes its stream. */
    private static final class Page {
        private final PDDocument doc;
        private final PDRectangle size;
        private final PDType1Font plain;
        private final PDType1Font bold;
        private PDPageContentStream stream;

        Page(PDDocument doc, PDRectangle size, PDType1Font plain, PDType1Font bold) throws IOException {
            this.doc = doc;
            this.size = size;
            this.plain = plain;
            this.bold = bold;
            PDPage p = new PDPage(size);
            doc.addPage(p);
            stream = new PDPageContentStream(doc, p);
        }

        Page next() throws IOException {
            stream.close();
            return new Page(doc, size, plain, bold);
        }

        float text(PDType1Font font, float pt, float x, float y, String s) throws IOException {
            stream.beginText();
            stream.setFont(font, pt);
            stream.newLineAtOffset(x, y);
            stream.showText(safe(s));
            stream.endText();
            return y - pt - 2;
        }

        void right(PDType1Font font, float pt, float xRight, float y, String s) throws IOException {
            String t = safe(s);
            float w = font.getStringWidth(t) / 1000 * pt;
            text(font, pt, xRight - w, y, t);
        }

        void close() throws IOException {
            stream.close();
        }
    }
}

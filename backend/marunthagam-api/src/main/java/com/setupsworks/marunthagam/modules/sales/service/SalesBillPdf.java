package com.setupsworks.marunthagam.modules.sales.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintLetterheadResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTaxRowResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTradeResponse;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Draws a posted bill as a plain A4 PDF with what the printed bill shows (the same fields of the business's print
 * design); a wholesale invoice is drawn by {@link TradeInvoicePdf}. Every amount is the stored one; nothing is added up here. Standard fonts only, so text is limited to Latin
 * characters; anything else is printed as "?" rather than failing the bill. Printed papers stay in English (ADR-0025).
 */
final class SalesBillPdf {

    record Data(SalesInvoiceDetailResponse invoice, SalesPrintLetterheadResponse letterhead, List<String> fields, String headerLines, String terms,
            String bankDetails, String declaration, List<SalesPrintTaxRowResponse> taxSummary, String irn, boolean practice,
            SalesPrintTradeResponse trade, String upiId, String copyMark) {

        /** The customer's own copy, which is no reprint and carries no mark. */
        Data(SalesInvoiceDetailResponse invoice, SalesPrintLetterheadResponse letterhead, List<String> fields, String headerLines, String terms,
                String bankDetails, String declaration, List<SalesPrintTaxRowResponse> taxSummary, String irn, boolean practice,
                SalesPrintTradeResponse trade, String upiId) {
            this(invoice, letterhead, fields, headerLines, terms, bankDetails, declaration, taxSummary, irn, practice, trade, upiId, null);
        }

        /** The same field switches as the printed bill. */
        boolean shows(String code) {
            return fields.contains(code);
        }
    }

    private static final float MARGIN = 40;
    private static final float WIDTH = PDRectangle.A4.getWidth();
    private static final float RIGHT = WIDTH - MARGIN;
    private static final float ITEM = 62;
    // Right edges of the number columns.
    private static final float QTY = 318; // hardcode-ok: a column position on the page, not money
    private static final float MRP = 368; // hardcode-ok: a column position on the page, not money
    private static final float RATE = 418; // hardcode-ok: a column position on the page, not money
    private static final float DISCOUNT = 464; // hardcode-ok: a column position on the page, not money
    private static final float GST = 498; // hardcode-ok: a column position on the page, not money
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private SalesBillPdf() {
    }

    static byte[] render(Data d) {
        if (d.trade() != null) {
            return TradeInvoicePdf.render(d);
        }
        try (PDDocument doc = new PDDocument(); Sheet sheet = new Sheet(doc)) {
            draw(sheet, d);
            sheet.close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The same words as the printed bill (web billTitle): a firm without a GSTIN prints a plain invoice. */
    static String title(Data d) {
        if (d.practice()) {
            return "PRACTICE - NOT A TAX INVOICE";
        }
        if (!d.invoice().billOfSupply()) {
            return "TAX INVOICE";
        }
        return d.invoice().compositionScheme() || has(d.letterhead().gstin()) ? "BILL OF SUPPLY" : "INVOICE";
    }

    private static void draw(Sheet s, Data d) throws IOException {
        SalesInvoiceDetailResponse inv = d.invoice();
        SalesPrintLetterheadResponse head = d.letterhead();
        if (has(d.copyMark())) {
            s.centre(s.bold, 9, d.copyMark());
        }
        s.centre(s.bold, 15, first(head.tradeName(), head.companyName()));
        if (has(head.tradeName()) && has(head.companyName()) && !head.tradeName().equals(head.companyName())) {
            s.centre(s.plain, 9, head.companyName());
        }
        s.centre(s.plain, 9, first(head.branchAddress(), head.companyAddress()));
        String phone = first(head.branchPhone(), head.companyPhone());
        if (has(phone)) {
            s.centre(s.plain, 9, "Phone " + phone);
        }
        if (has(head.gstin())) {
            s.centre(s.plain, 9, "GSTIN " + head.gstin());
        }
        if (d.shows("DRUG_LICENCE") && has(inv.sellerDl())) {
            s.centre(s.plain, 9, "Drug licence " + inv.sellerDl());
        }
        if (d.shows("HEADER_LINES")) {
            for (String line : lines(d.headerLines())) {
                s.centre(s.plain, 9, line);
            }
        }
        s.y -= 4;
        s.centre(s.bold, 11, title(d));
        if (has(head.billStatement())) {
            s.centre(s.plain, 9, head.billStatement());
        }
        s.rule();

        s.pair("Invoice no. " + inv.docNo(), "Date " + inv.docDate().format(DATE));
        var customer = inv.customer();
        s.paragraph(s.plain, 9, "Customer: " + (customer != null && has(customer.name()) ? customer.name() : "Walk-in customer"));
        if (customer != null && has(customer.gstin())) {
            s.paragraph(s.plain, 9, "Customer GSTIN: " + customer.gstin());
        }
        var counter = inv.counter();
        if (counter != null) {
            if (has(counter.mobile())) {
                s.paragraph(s.plain, 9, "Mobile: " + counter.mobile());
            }
            String patient = String.join(", ", java.util.stream.Stream.of(
                    counter.age() == null ? null : counter.age() + " years", counter.gender()).filter(SalesBillPdf::has).toList());
            if (has(patient)) {
                s.paragraph(s.plain, 9, "Patient: " + patient);
            }
            if (has(counter.address())) {
                s.paragraph(s.plain, 9, "Address: " + counter.address());
            }
            if (has(counter.doctorName())) {
                s.paragraph(s.plain, 9, "Doctor: " + counter.doctorName());
            }
        }
        boolean igst = d.taxSummary().stream().anyMatch(r -> nonZero(r.igst()));
        if (igst && counter != null && has(counter.placeOfSupply())) {
            s.paragraph(s.plain, 9, "Place of supply: " + counter.placeOfSupply());
        }
        if (d.shows("DRUG_LICENCE") && has(inv.buyerDl())) {
            s.paragraph(s.plain, 9, "Buyer DL: " + inv.buyerDl());
        }
        if (has(inv.paymentMode())) {
            s.paragraph(s.plain, 9, "Payment: " + inv.paymentMode());
        }
        s.rule();

        columns(s, d);
        FreeGoods.Lines goods = FreeGoods.onTheirLines(inv.lines());
        int no = 0;
        for (var l : goods.lines()) {
            no++;
            List<String> name = s.wrap(s.plain, 9, l.itemName(), QTY - ITEM - 46);
            List<String> batch = new ArrayList<>();
            if (d.shows("BATCH_EXPIRY")) {
                if (has(l.batchNo())) {
                    batch.add("Batch " + l.batchNo());
                }
                if (l.expiryDate() != null) {
                    batch.add("Exp " + l.expiryDate().format(DATE));
                }
            }
            if (s.room((name.size() + 1) * 11f)) {
                columns(s, d);
            }
            s.text(s.plain, 9, MARGIN, String.valueOf(no));
            s.right(s.plain, 9, QTY, quantity(l.qty()) + (nonZero(l.freeQty()) ? " +" + quantity(l.freeQty()) : ""));
            if (d.shows("MRP") && l.mrp() != null) {
                s.right(s.plain, 9, MRP, money(l.mrp()));
            }
            s.right(s.plain, 9, RATE, money(l.rate()));
            if (d.shows("DISCOUNT") && nonZero(l.discount())) {
                s.right(s.plain, 9, DISCOUNT, money(l.discount()));
            }
            if (d.shows("GST_RATE")) {
                s.right(s.plain, 9, GST, money(l.gstRate()));
            }
            s.right(s.plain, 9, RIGHT, money(l.lineTotal()));
            for (String part : name) {
                s.text(s.plain, 9, ITEM, part);
                s.y -= 11;
            }
            if (!batch.isEmpty()) {
                s.text(s.plain, 8, ITEM, String.join("  |  ", batch));
                s.y -= 11;
            }
            s.y -= 2;
        }
        if (counter != null && counter.services() != null) {
            for (var service : counter.services()) {
                if (s.room(24)) {
                    columns(s, d);
                }
                s.right(s.plain, 9, QTY, quantity(service.qty()));
                s.right(s.plain, 9, RATE, money(service.rate()));
                if (d.shows("GST_RATE")) {
                    s.right(s.plain, 9, GST, money(service.gstRate()));
                }
                s.right(s.plain, 9, RIGHT, money(service.lineTotal()));
                s.text(s.plain, 9, ITEM, service.name());
                s.y -= 11;
                s.text(s.plain, 8, ITEM, "SAC " + service.sacCode());
                s.y -= 13;
            }
        }
        s.rule();

        if (d.shows("TAX_SUMMARY") && !d.taxSummary().isEmpty() && !inv.billOfSupply()) {
            s.room((d.taxSummary().size() + 1) * 11f + 8);
            s.text(s.bold, 8, MARGIN, "GST %");
            s.right(s.bold, 8, 160, "Taxable");
            s.right(s.bold, 8, 230, "CGST");
            s.right(s.bold, 8, 300, "SGST");
            if (igst) {
                s.right(s.bold, 8, 370, "IGST");
            }
            s.y -= 11;
            for (SalesPrintTaxRowResponse r : d.taxSummary()) {
                s.text(s.plain, 8, MARGIN, r.gstRate());
                s.right(s.plain, 8, 160, money(r.taxable()));
                s.right(s.plain, 8, 230, money(r.cgst()));
                s.right(s.plain, 8, 300, money(r.sgst()));
                if (igst) {
                    s.right(s.plain, 8, 370, money(r.igst()));
                }
                s.y -= 11;
            }
            s.rule();
        }

        var t = FreeGoods.without(goods.worth(), inv);
        s.room(110);
        s.total("Sub total", t.gross());
        if (nonZero(t.discount())) {
            s.total("Discount", t.discount());
        }
        if (counter != null && counter.services() != null && !counter.services().isEmpty()) {
            s.total("Services", counter.servicesTotal());
        }
        if (!inv.billOfSupply()) {
            s.total("Taxable value", t.taxable());
            s.total("GST", t.tax());
        }
        if (nonZero(t.roundOff())) {
            s.total("Round off", t.roundOff());
        }
        s.text(s.bold, 11, 370, "Total Rs");
        s.right(s.bold, 11, RIGHT, money(t.net()));
        s.y -= 18;
        s.paragraph(s.plain, 9, AmountInWords.rupees(new BigDecimal(t.net())));

        if (has(d.irn())) {
            s.paragraph(s.plain, 8, "E-invoice IRN: " + d.irn());
        }
        List<String> wording = new ArrayList<>();
        if (d.shows("TERMS")) {
            wording.addAll(lines(d.terms()));
        }
        if (d.shows("BANK_DETAILS") && !"RETAIL".equals(inv.saleType())) {
            wording.addAll(lines(d.bankDetails()));
        }
        if (d.shows("DECLARATION")) {
            wording.addAll(lines(d.declaration()));
        }
        if (!wording.isEmpty()) {
            s.rule();
            for (String line : wording) {
                s.paragraph(s.plain, 8, line);
            }
        }
        s.rule();
        if (d.shows("PHARMACIST") && has(inv.pharmacistName())) {
            s.paragraph(s.plain, 9, "Pharmacist " + inv.pharmacistName()
                    + (has(inv.pharmacistRegNo()) ? " - Reg. " + inv.pharmacistRegNo() : ""));
        }
        s.paragraph(s.plain, 8, "E. & O.E.");
    }

    private static void columns(Sheet s, Data d) throws IOException {
        s.text(s.bold, 9, MARGIN, "#");
        s.text(s.bold, 9, ITEM, "Item");
        s.right(s.bold, 9, QTY, "Qty");
        if (d.shows("MRP")) {
            s.right(s.bold, 9, MRP, "MRP");
        }
        s.right(s.bold, 9, RATE, "Rate");
        if (d.shows("DISCOUNT")) {
            s.right(s.bold, 9, DISCOUNT, "Disc");
        }
        if (d.shows("GST_RATE")) {
            s.right(s.bold, 9, GST, "GST %");
        }
        s.right(s.bold, 9, RIGHT, "Amount");
        s.y -= 14;
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }

    private static String first(String a, String b) {
        return has(a) ? a : b == null ? "" : b;
    }

    private static List<String> lines(String text) {
        return has(text) ? text.lines().filter(SalesBillPdf::has).toList() : List.of();
    }

    private static boolean nonZero(String amount) {
        return has(amount) && new BigDecimal(amount).signum() != 0;
    }

    private static String money(String amount) {
        return amount == null ? "" : new BigDecimal(amount).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String quantity(String qty) {
        return new BigDecimal(qty).stripTrailingZeros().toPlainString();
    }

    /** The page being drawn and where the next line goes; opens another page when one is full. */
    private static final class Sheet implements AutoCloseable {
        final PDFont plain = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        final PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        private final PDDocument doc;
        private PDPageContentStream stream;
        float y;

        Sheet(PDDocument doc) throws IOException {
            this.doc = doc;
            open();
        }

        private void open() throws IOException {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            stream = new PDPageContentStream(doc, page);
            y = PDRectangle.A4.getHeight() - MARGIN;
        }

        /** True when a new page had to be started to fit {@code height}. */
        boolean room(float height) throws IOException {
            if (y - height >= MARGIN) {
                return false;
            }
            stream.close();
            open();
            return true;
        }

        void text(PDFont font, float pt, float x, String s) throws IOException {
            stream.beginText();
            stream.setFont(font, pt);
            stream.newLineAtOffset(x, y);
            stream.showText(safe(s));
            stream.endText();
        }

        void right(PDFont font, float pt, float edge, String s) throws IOException {
            text(font, pt, edge - width(font, pt, safe(s)), s);
        }

        void centre(PDFont font, float pt, String s) throws IOException {
            for (String line : wrap(font, pt, s, RIGHT - MARGIN)) {
                text(font, pt, (WIDTH - width(font, pt, line)) / 2, line);
                y -= pt + 3;
            }
        }

        void paragraph(PDFont font, float pt, String s) throws IOException {
            for (String line : wrap(font, pt, s, RIGHT - MARGIN)) {
                room(pt + 3);
                text(font, pt, MARGIN, line);
                y -= pt + 3;
            }
        }

        void pair(String left, String rightText) throws IOException {
            text(bold, 9, MARGIN, left);
            right(plain, 9, RIGHT, rightText);
            y -= 12;
        }

        void total(String label, String amount) throws IOException {
            text(plain, 9, 370, label);
            right(plain, 9, RIGHT, money(amount));
            y -= 12;
        }

        void rule() throws IOException {
            stream.setLineWidth(0.5f);
            stream.moveTo(MARGIN, y + 4);
            stream.lineTo(RIGHT, y + 4);
            stream.stroke();
            y -= 9;
        }

        List<String> wrap(PDFont font, float pt, String s, float max) throws IOException {
            return SalesBillPdf.wrap(font, pt, s, max);
        }

        @Override
        public void close() throws IOException {
            if (stream != null) {
                stream.close();
                stream = null;
            }
        }
    }

    static List<String> wrap(PDFont font, float pt, String s, float max) throws IOException {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : safe(s).split(" ")) {
            if (!line.isEmpty() && width(font, pt, line + " " + word) > max) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (!line.isEmpty()) {
                line.append(' ');
            }
            line.append(word);
            while (width(font, pt, line.toString()) > max && line.length() > 1) {
                int cut = line.length() - 1;
                while (cut > 1 && width(font, pt, line.substring(0, cut)) > max) {
                    cut--;
                }
                out.add(line.substring(0, cut));
                line.delete(0, cut);
            }
        }
        out.add(line.toString());
        return out;
    }

    private static float width(PDFont font, float pt, String s) throws IOException {
        return font.getStringWidth(s) / 1000 * pt;
    }

    static String safe(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            b.append(c >= 32 && c <= 126 ? c : Character.isWhitespace(c) || c == '\u00a0' ? ' ' : '?');
        }
        return b.toString();
    }
}

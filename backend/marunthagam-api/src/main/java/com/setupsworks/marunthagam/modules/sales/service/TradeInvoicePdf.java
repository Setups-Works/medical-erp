package com.setupsworks.marunthagam.modules.sales.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintLetterheadResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTaxRowResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTradeLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTradeResponse;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * The wholesale invoice as the trade prints it (DOC-07): one ruled A4 form with the seller, the buyer, the document box, the
 * goods, the GST table, the totals, the bank details and the signature. The same facts and field switches as the web sheet
 * {@code TradeInvoiceSheet}. Every amount is the stored one or comes from {@link TradeInvoiceFacts}. English and Latin
 * characters only, like {@link SalesBillPdf}.
 */
final class TradeInvoicePdf {

    private static final float LEFT = 27;
    private static final float TOP = PDRectangle.A4.getHeight() - 30;
    private static final float RIGHT = PDRectangle.A4.getWidth() - LEFT;
    private static final float MIDDLE = 330; // hardcode-ok: a column position on the page, not money
    private static final float SELLER_HEIGHT = 92;
    private static final float BUYER_HEIGHT = 104;
    private static final float HEAD_ROW = 16;
    private static final float LINE = 10;
    private static final float BODY_BOTTOM = 290; // hardcode-ok: a height on the page, not money
    private static final float SMALL = 7.5f;
    private static final float TEXT = 8.5f;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter EXPIRY = DateTimeFormatter.ofPattern("MM/yy");

    private record Column(String title, float width, boolean number, BiFunction<SalesInvoiceLineResponse, SalesPrintTradeLineResponse, String> value) {
    }

    private record Row(SalesInvoiceLineResponse line, List<String> name) {
        float height() {
            return name.size() * LINE + 2;
        }
    }

    private final PDFont plain = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final SalesBillPdf.Data d;
    private final SalesInvoiceDetailResponse inv;
    private final FreeGoods.Lines goods;
    private final SalesPrintTradeResponse trade;
    private final List<Column> columns;
    private final float nameWidth;
    private PDPageContentStream out;

    private TradeInvoicePdf(SalesBillPdf.Data d) {
        this.d = d;
        this.inv = d.invoice();
        this.goods = FreeGoods.onTheirLines(inv.lines());
        this.trade = d.trade();
        List<Column> rest = columns(d);
        this.nameWidth = RIGHT - LEFT - (float) rest.stream().mapToDouble(Column::width).sum();
        List<Column> all = new ArrayList<>(rest);
        all.add(1, new Column("Product Name", nameWidth, false, (l, t) -> ""));
        this.columns = all;
    }

    static byte[] render(SalesBillPdf.Data d) {
        try (PDDocument doc = new PDDocument()) {
            new TradeInvoicePdf(d).draw(doc);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            doc.save(bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Column> columns(SalesBillPdf.Data d) {
        List<Column> c = new ArrayList<>();
        c.add(new Column("No", 17, true, (l, t) -> String.valueOf(l.lineNo())));
        if (d.shows("PACK")) {
            c.add(new Column("Pack", 36, false, (l, t) -> t == null ? "" : t.pack()));
        }
        if (d.shows("MANUFACTURER")) {
            c.add(new Column("Mfr", 25, false, (l, t) -> t == null ? "" : t.maker()));
        }
        if (d.shows("BATCH_EXPIRY")) {
            c.add(new Column("Batch", 56, false, (l, t) -> l.batchNo()));
            c.add(new Column("Exp", 27, false, (l, t) -> l.expiryDate() == null ? "" : l.expiryDate().format(EXPIRY)));
        }
        if (d.shows("MRP")) {
            c.add(new Column("MRP", 38, true, (l, t) -> money(l.mrp())));
        }
        c.add(new Column("Qty", 27, true, (l, t) -> quantity(l.qty())));
        c.add(new Column("Free", 22, true, (l, t) -> nonZero(l.freeQty()) ? quantity(l.freeQty()) : ""));
        c.add(new Column("Rate", 39, true, (l, t) -> money(l.rate())));
        if (d.shows("DISCOUNT")) {
            c.add(new Column("Disc", 32, true, (l, t) -> nonZero(l.discount()) ? money(l.discount()) : ""));
        }
        if (d.shows("GST_RATE") && !d.invoice().billOfSupply()) {
            c.add(new Column("GST%", 25, true, (l, t) -> quantity(l.gstRate()) + "%"));
        }
        c.add(new Column("Amount", 48, true, (l, t) -> t == null ? "" : money(t.amount())));
        if (d.shows("HSN")) {
            c.add(new Column("HSN", 37, false, (l, t) -> l.hsnCode()));
        }
        return c;
    }

    private void draw(PDDocument doc) throws IOException {
        Map<Integer, SalesPrintTradeLineResponse> extras = trade.lines().stream().collect(Collectors.toMap(SalesPrintTradeLineResponse::lineNo, t -> t));
        List<List<Row>> pages = pages();
        for (int i = 0; i < pages.size(); i++) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                out = stream;
                out.setLineWidth(0.6f);
                if (has(d.copyMark())) {
                    centre(bold, TEXT, (LEFT + RIGHT) / 2, TOP + 8, d.copyMark());
                }
                seller();
                buyer(i + 1, pages.size());
                goods(pages.get(i), extras);
                if (i == pages.size() - 1) {
                    foot();
                } else {
                    right(plain, TEXT, RIGHT - 4, BODY_BOTTOM - 14, "Continued on page " + (i + 2));
                }
            }
        }
    }

    /** Rows are shared out before drawing, so every page can say how many pages there are. */
    private List<List<Row>> pages() throws IOException {
        float room = bodyTop() - HEAD_ROW - 6 - BODY_BOTTOM;
        List<List<Row>> pages = new ArrayList<>();
        List<Row> page = new ArrayList<>();
        float used = 0;
        for (SalesInvoiceLineResponse l : goods.lines()) {
            Row row = new Row(l, wrap(plain, SMALL, l.itemName(), nameWidth - 5));
            if (!page.isEmpty() && used + row.height() > room) {
                pages.add(page);
                page = new ArrayList<>();
                used = 0;
            }
            page.add(row);
            used += row.height();
        }
        pages.add(page);
        return pages;
    }

    private static float bodyTop() {
        return TOP - SELLER_HEIGHT - BUYER_HEIGHT;
    }

    // ---------------------------------------------------------------- blocks

    private void seller() throws IOException {
        SalesPrintLetterheadResponse h = d.letterhead();
        box(LEFT, TOP - SELLER_HEIGHT, RIGHT, TOP);
        float y = TOP - 16;
        text(bold, 14, LEFT + 6, y, first(h.tradeName(), h.companyName()));
        y -= 13;
        for (String line : wrap(plain, TEXT, first(h.branchAddress(), h.companyAddress()), MIDDLE - LEFT - 10)) {
            text(plain, TEXT, LEFT + 6, y, line);
            y -= LINE;
        }
        String phone = first(h.branchPhone(), h.companyPhone());
        if (has(phone)) {
            text(plain, TEXT, LEFT + 6, y, "Phone: " + phone);
            y -= LINE;
        }
        if (has(h.companyEmail())) {
            text(plain, TEXT, LEFT + 6, y, "Email: " + h.companyEmail());
            y -= LINE;
        }
        if (d.shows("HEADER_LINES")) {
            for (String line : lines(d.headerLines())) {
                if (y > TOP - SELLER_HEIGHT + 4) {
                    text(plain, SMALL, LEFT + 6, y, line);
                    y -= LINE;
                }
            }
        }
        float ry = TOP - 16;
        if (has(h.gstin())) {
            fact(MIDDLE + 40, ry, 50, "GST No", h.gstin());
            ry -= 13;
        }
        if (d.shows("DRUG_LICENCE") && has(inv.sellerDl())) {
            for (String line : numbered(inv.sellerDl())) {
                fact(MIDDLE + 40, ry, 50, ry == TOP - 16 || ry == TOP - 29 ? "DL No" : "", line);
                ry -= LINE;
            }
        }
        if (has(h.billStatement())) {
            for (String line : wrap(plain, SMALL, h.billStatement(), RIGHT - MIDDLE - 44)) {
                text(plain, SMALL, MIDDLE + 40, ry, line);
                ry -= LINE;
            }
        }
    }

    private void buyer(int page, int pages) throws IOException {
        float top = TOP - SELLER_HEIGHT;
        float bottom = top - BUYER_HEIGHT;
        box(LEFT, bottom, RIGHT, top);
        line(MIDDLE, bottom, MIDDLE, top);
        var c = inv.customer();
        float y = top - 12;
        if (has(trade.buyerCode())) {
            text(plain, TEXT, LEFT + 6, y, "Customer code: " + trade.buyerCode());
            y -= 12;
        }
        text(bold, 9.5f, LEFT + 6, y, c == null || !has(c.name()) ? "Customer" : c.name());
        y -= 11;
        for (String line : wrap(plain, TEXT, first(trade.buyerAddress(), ""), MIDDLE - LEFT - 12)) {
            text(plain, TEXT, LEFT + 6, y, line);
            y -= LINE;
        }
        fact(LEFT + 6, y, 40, "Pin", trade.buyerPincode());
        fact(LEFT + 130, y, 40, "Mob", trade.buyerPhone());
        y -= LINE + 1;
        if (d.shows("DRUG_LICENCE")) {
            fact(LEFT + 6, y, 40, "DL No", trade.buyerLicences());
            y -= LINE + 1;
        }
        fact(LEFT + 6, y, 40, "GST No", c == null ? null : c.gstin());
        y -= LINE + 1;
        fact(LEFT + 6, y, 72, "Place of supply", trade.placeOfSupply());

        centre(bold, 11, (MIDDLE + RIGHT) / 2, top - 13, SalesBillPdf.title(d));
        float x = MIDDLE + 6;
        y = top - 27;
        fact(x, y, 58, "Inv No", inv.docNo());
        right(plain, TEXT, RIGHT - 5, top - 13, "Page " + page + " / " + pages);
        y -= LINE;
        fact(x, y, 58, "Date", inv.docDate().format(DATE));
        y -= LINE;
        fact(x, y, 58, "Due Date", trade.dueDate().format(DATE));
        y -= LINE;
        if (d.shows("SALESMAN")) {
            fact(x, y, 58, "Sales Agent", trade.salesAgent());
            y -= LINE;
            fact(x, y, 58, "Cell", trade.salesAgentPhone());
            y -= LINE;
        }
        if (has(trade.orderNo())) {
            fact(x, y, 58, "Order No", trade.orderNo() + (trade.orderDate() == null ? "" : "  " + trade.orderDate().format(DATE)));
            y -= LINE;
        }
        if (d.shows("TRANSPORT")) {
            fact(x, y, 58, "Transport", joined(trade.transporter(), trade.vehicleNo()));
            y -= LINE;
            fact(x, y, 58, "Cases", trade.cases() == null ? null : String.valueOf(trade.cases()));
            if (has(trade.lrNo())) {
                fact(x + 90, y, 30, "L.R.", trade.lrNo() + (trade.lrDate() == null ? "" : "  " + trade.lrDate().format(DATE)));
            }
        }
    }

    private void goods(List<Row> rows, Map<Integer, SalesPrintTradeLineResponse> extras) throws IOException {
        float top = bodyTop();
        box(LEFT, BODY_BOTTOM, RIGHT, top);
        line(LEFT, top - HEAD_ROW, RIGHT, top - HEAD_ROW);
        float x = LEFT;
        for (Column c : columns) {
            if (x > LEFT) {
                line(x, BODY_BOTTOM, x, top);
            }
            centre(bold, SMALL, x + c.width() / 2, top - 11, c.title());
            x += c.width();
        }
        float y = top - HEAD_ROW - 10;
        for (Row row : rows) {
            x = LEFT;
            SalesPrintTradeLineResponse extra = extras.get(row.line().lineNo());
            for (Column c : columns) {
                String value = c == columns.get(0) ? String.valueOf(goods.lines().indexOf(row.line()) + 1) : fit(c.value().apply(row.line(), extra), c.width() - 3);
                if (c.number()) {
                    right(plain, SMALL, x + c.width() - 2, y, value);
                } else {
                    text(plain, SMALL, x + 2, y, value);
                }
                x += c.width();
            }
            float ny = y;
            for (String part : row.name()) {
                text(plain, SMALL, LEFT + columns.get(0).width() + 2, ny, part);
                ny -= LINE;
            }
            y -= row.height();
        }
    }

    private void foot() throws IOException {
        float totalsLeft = 380; // hardcode-ok: a column position on the page, not money
        float netTop = BODY_BOTTOM - 116;
        float netBottom = netTop - 20;
        box(LEFT, netBottom, RIGHT, BODY_BOTTOM);
        line(totalsLeft, netBottom, totalsLeft, BODY_BOTTOM);
        line(totalsLeft, netTop, RIGHT, netTop);
        text(plain, TEXT, LEFT + 6, BODY_BOTTOM - 13, "Total Qty: " + trade.totalQty());
        text(plain, TEXT, LEFT + 130, BODY_BOTTOM - 13, "Total Items: " + goods.lines().size());
        if (d.shows("TAX_SUMMARY") && !inv.billOfSupply()) {
            gstTable(BODY_BOTTOM - 20, totalsLeft);
        }
        if (d.shows("OUTSTANDING") && trade.outstanding() != null) {
            text(plain, TEXT, LEFT + 6, netBottom + 7, "Total Outstandings: " + trade.outstanding());
            text(plain, TEXT, LEFT + 220, netBottom + 7, "Due bills: " + trade.dueBills());
        }

        var t = FreeGoods.without(goods.worth(), inv);
        float y = BODY_BOTTOM - 12;
        y = total(totalsLeft, y, "Sub Total", t.gross());
        y = total(totalsLeft, y, "Discount", t.discount());
        if (!inv.billOfSupply()) {
            y = total(totalsLeft, y, "Tax Amount", t.tax());
        }
        y = total(totalsLeft, y, "Freight", trade.freight());
        for (var charge : trade.charges()) {
            y = total(totalsLeft, y, charge.label(), charge.amount());
        }
        if (nonZero(trade.tcs())) {
            y = total(totalsLeft, y, "TCS", trade.tcs());
        }
        boolean credited = nonZero(trade.creditNotes());
        if (!credited) {
            y = total(totalsLeft, y, "Credit Note", trade.creditNotes());
        }
        total(totalsLeft, y, "Round off", t.roundOff());
        text(bold, 11, totalsLeft + 6, netBottom + 6, "Net Amount");
        right(bold, 13, RIGHT - 5, netBottom + 6, money(t.net()));

        float wordsBottom = netBottom - 16;
        box(LEFT, wordsBottom, RIGHT, netBottom);
        text(bold, SMALL, LEFT + 6, wordsBottom + 5, fit(AmountInWords.rupees(new BigDecimal(t.net())), totalsLeft - LEFT + 20));
        if (credited) {
            right(plain, SMALL, RIGHT - 5, wordsBottom + 5, "Less credit notes " + money(trade.creditNotes()) + ", payable " + money(trade.payable()));
        }

        float bankBottom = wordsBottom - 74;
        box(LEFT, bankBottom, RIGHT, wordsBottom);
        line(totalsLeft, bankBottom, totalsLeft, wordsBottom);
        y = wordsBottom - 12;
        if (d.shows("BANK_DETAILS") && has(d.bankDetails())) {
            text(bold, TEXT, LEFT + 6, y, "BANK DETAILS:");
            y -= LINE + 1;
            y = paragraphs(d.bankDetails(), LEFT + 14, y, totalsLeft - LEFT - 20, bankBottom + 12);
        }
        if (d.shows("UPI_QR") && has(d.upiId())) {
            text(plain, TEXT, LEFT + 6, Math.max(y, bankBottom + 4), "UPI: " + d.upiId());
        }
        if (d.shows("SIGNATURE")) {
            text(bold, TEXT, totalsLeft + 6, wordsBottom - 12, fit("For " + first(d.letterhead().tradeName(), d.letterhead().companyName()), 180));
            right(plain, TEXT, RIGHT - 5, bankBottom + 6, "Authorised Signatory");
        }

        y = bankBottom - 11;
        if (has(d.irn())) {
            y = paragraphs("E-invoice IRN: " + d.irn(), LEFT + 2, y, RIGHT - LEFT - 4, 14);
        }
        String wording = String.join("\n", java.util.stream.Stream.of(
                d.shows("TERMS") && has(d.terms()) ? "Terms & Conditions: " + d.terms() : null,
                d.shows("DECLARATION") ? d.declaration() : null).filter(TradeInvoicePdf::has).toList());
        y = paragraphs(wording, LEFT + 2, y, RIGHT - LEFT - 40, 14);
        right(plain, SMALL, RIGHT - 2, bankBottom - 11, "E. & O.E.");
    }

    private void gstTable(float top, float edge) throws IOException {
        float row = 14;
        float label = 44;
        List<String> rates = trade.gstRates();
        Map<BigDecimal, SalesPrintTaxRowResponse> byRate = d.taxSummary().stream()
                .collect(Collectors.toMap(r -> new BigDecimal(r.gstRate()).stripTrailingZeros(), r -> r));
        float width = (edge - LEFT - label) / Math.max(1, rates.size());
        List<String> names = List.of("Sales", "IGST", "CGST", "SGST");
        for (int i = 0; i <= names.size() + 1; i++) {
            line(LEFT, top - i * row, edge, top - i * row);
        }
        float bottom = top - (names.size() + 1) * row;
        for (int i = 0; i < names.size(); i++) {
            text(bold, SMALL, LEFT + 5, top - (i + 2) * row + 4, names.get(i));
        }
        for (int c = 0; c < rates.size(); c++) {
            float x = LEFT + label + c * width;
            line(x, bottom, x, top);
            BigDecimal rate = new BigDecimal(rates.get(c)).stripTrailingZeros();
            centre(bold, SMALL, x + width / 2, top - row + 4, "GST-" + rate.toPlainString() + "%");
            SalesPrintTaxRowResponse r = byRate.get(rate);
            if (r != null) {
                List<String> values = List.of(r.taxable(), r.igst(), r.cgst(), r.sgst());
                for (int i = 0; i < values.size(); i++) {
                    if (nonZero(values.get(i))) {
                        right(plain, SMALL, x + width - 3, top - (i + 2) * row + 4, money(values.get(i)));
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- drawing

    private float total(float left, float y, String label, String amount) throws IOException {
        text(plain, TEXT, left + 6, y, label);
        text(plain, TEXT, left + 82, y, ":");
        right(plain, TEXT, RIGHT - 5, y, money(amount));
        return y - 10.3f; // ten rows fit above the net amount
    }

    private float paragraphs(String text, float x, float from, float width, float floor) throws IOException {
        float y = from;
        for (String line : lines(text)) {
            for (String part : wrap(plain, SMALL, line, width)) {
                if (y < floor) {
                    return y;
                }
                text(plain, SMALL, x, y, part);
                y -= LINE - 1;
            }
        }
        return y;
    }

    private void fact(float x, float y, float width, String label, String value) throws IOException {
        text(plain, TEXT, x, y, label);
        text(plain, TEXT, x + width, y, label.isEmpty() ? "" : ":");
        text(plain, TEXT, x + width + 6, y, value);
    }

    private void box(float left, float bottom, float right, float top) throws IOException {
        out.addRect(left, bottom, right - left, top - bottom);
        out.stroke();
    }

    private void line(float x1, float y1, float x2, float y2) throws IOException {
        out.moveTo(x1, y1);
        out.lineTo(x2, y2);
        out.stroke();
    }

    private void text(PDFont font, float pt, float x, float y, String s) throws IOException {
        out.beginText();
        out.setFont(font, pt);
        out.newLineAtOffset(x, y);
        out.showText(SalesBillPdf.safe(s));
        out.endText();
    }

    private void right(PDFont font, float pt, float edge, float y, String s) throws IOException {
        text(font, pt, edge - width(font, pt, s), y, s);
    }

    private void centre(PDFont font, float pt, float middle, float y, String s) throws IOException {
        text(font, pt, middle - width(font, pt, s) / 2, y, s);
    }

    private static float width(PDFont font, float pt, String s) throws IOException {
        return font.getStringWidth(SalesBillPdf.safe(s)) / 1000 * pt;
    }

    /** Cuts what cannot fit its cell; the product name is wrapped instead, never cut. */
    private String fit(String s, float max) throws IOException {
        String v = SalesBillPdf.safe(s);
        while (!v.isEmpty() && width(plain, SMALL, v) > max) {
            v = v.substring(0, v.length() - 1);
        }
        return v;
    }

    private static List<String> wrap(PDFont font, float pt, String s, float max) throws IOException {
        return SalesBillPdf.wrap(font, pt, s, max);
    }

    /** Several licence numbers in one field, one per line. */
    private static List<String> numbered(String numbers) {
        return java.util.Arrays.stream(numbers.split("[,;]")).map(String::trim).filter(TradeInvoicePdf::has).limit(4).toList();
    }

    private static String joined(String a, String b) {
        return java.util.stream.Stream.of(a, b).filter(TradeInvoicePdf::has).collect(Collectors.joining(", "));
    }

    private static List<String> lines(String text) {
        return has(text) ? text.lines().filter(TradeInvoicePdf::has).toList() : List.of();
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }

    private static String first(String a, String b) {
        return has(a) ? a : b == null ? "" : b;
    }

    private static boolean nonZero(String amount) {
        return has(amount) && new BigDecimal(amount).signum() != 0;
    }

    private static String money(String amount) {
        return has(amount) ? new BigDecimal(amount).setScale(2, RoundingMode.HALF_UP).toPlainString() : "";
    }

    private static String quantity(String qty) {
        return new BigDecimal(qty).stripTrailingZeros().toPlainString();
    }
}

package com.setupsworks.marunthagam.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceCustomerResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailTotalsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintLetterheadResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTaxRowResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTradeLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTradeResponse;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

/** The wholesale paper (DOC-07): every block is filled from the invoice, and a long invoice says which page it is. Made-up names. */
class TradeInvoicePdfTest {

    private static final List<String> ALL = List.of("DRUG_LICENCE", "BATCH_EXPIRY", "MRP", "DISCOUNT", "GST_RATE", "TAX_SUMMARY", "TERMS",
            "BANK_DETAILS", "DECLARATION", "UPI_QR", "PACK", "MANUFACTURER", "HSN", "SALESMAN", "TRANSPORT", "OUTSTANDING", "SIGNATURE");

    private static final String[][] GOODS = {
            { "SAMPLE IV FLUID 500ML", "1'S", "JOH", "BATCH00001", "41.08", "10", "25.65", "256.50" },
            { "SAMPLE SYRINGE 2ML", "1'S", null, "S2-0001", "11.25", "100", "2.85", "285.00" },
            { "SAMPLE-M TABS", "10'S", "PII", "VGT263731", "230.00", "10", "26.80", "268.00" },
            { "SAMPLE A TAB", "10'S", null, "ALT10702", "65.00", "20", "10.75", "215.00" },
            { "SAMPLE 500 TAB", "15'S", "HOR", "TJ-25342", "14.95", "15", "11.62", "174.30" },
            { "SAMPLE QUINE 250MG TAB WITH A LONG TRADE NAME", "10'S", "VYA", "LPT2627265", "15.12", "20", "12.50", "250.00" },
            { "SAMPLE 150MG TAB", "30'S", "LAB", "PYLTL008", "61.85", "20", "26.50", "530.00" } };

    private static SalesBillPdf.Data data(int lineCount, String credited, String payable) {
        List<SalesInvoiceLineResponse> lines = new ArrayList<>();
        List<SalesPrintTradeLineResponse> extras = new ArrayList<>();
        for (int i = 0; i < lineCount; i++) {
            String[] g = GOODS[i % GOODS.length];
            lines.add(new SalesInvoiceLineResponse(UUID.randomUUID(), i + 1, UUID.randomUUID(), g[0], g[3], LocalDate.of(2028, 7, 31), g[5], "0.0000", g[4],
                    g[6], "0.00", "0.0000", "5.0000", g[7], "0.0000", "0.0000", "0.0000", g[7], "3004"));
            extras.add(new SalesPrintTradeLineResponse(i + 1, g[1], g[2], g[2], g[7]));
        }
        var totals = new SalesInvoiceDetailTotalsResponse("1978.8000", "0.0000", "1978.8000", "49.4800", "49.4800", "0.0000", "0.0000", "98.9600", "0.2400", "2078.0000");
        var invoice = new SalesInvoiceDetailResponse(UUID.randomUUID(), "INV/1001", LocalDate.of(2026, 12, 25), UUID.randomUUID(), "Main", UUID.randomUUID(),
                "Sample Distributors", "POSTED", "WHOLESALE", new SalesInvoiceCustomerResponse(UUID.randomUUID(), "SAMPLE RETAIL MEDICALS", null), "Credit", "A4",
                false, false, "0.00", "0.00", "0.00", "0.00", "SAMPLE/DL/20", "SAMPLE/OUR/20B, SAMPLE/OUR/21B", null, null, null, null, lines, totals,
                null, null, null, null, 0, List.of(), null);
        var trade = new SalesPrintTradeResponse("10001", "No 1, Sample Road, Sample Town", "600001", "9000000001", "SAMPLE/DL/20, SAMPLE/DL/21", "Tamil Nadu",
                "Sample Agent", "9000000002", LocalDate.of(2027, 1, 24), null, null, "Sample Lorry Service", "TN01AB1234", "LR77", null, 3, "195",
                lineCount, extras, List.of("0.00", "5.00", "12.00", "18.00", "40.00"), "0.00", List.of(), "0.00", credited, payable, "163867.99", 69);
        return new SalesBillPdf.Data(invoice,
                new SalesPrintLetterheadResponse("Sample Distributors", "SAMPLE DISTRIBUTORS", "33ABCDE1234F1Z5", null, null, null,
                        "10 First Floor, Sample Nagar, Sample Town, 600001", "9000000003", null),
                ALL, null, "Subject to local jurisdiction. Check the goods before taking delivery.",
                "Bank Name: SAMPLE BANK\nBranch: SAMPLE TOWN\nAcc No: 000111222333\nIFSC: SBIN0000000", "The particulars given are true and correct.",
                List.of(new SalesPrintTaxRowResponse("5.00", "1978.8000", "49.4800", "49.4800", "0.0000")), null, false, trade, "shop@samplebank");
    }

    @Test
    void aDuplicateSaysSoOnEveryPage() throws IOException {
        var d = data(70, "0.00", "2078.00");
        var copy = new SalesBillPdf.Data(d.invoice(), d.letterhead(), d.fields(), d.headerLines(), d.terms(), d.bankDetails(), d.declaration(), d.taxSummary(),
                d.irn(), d.practice(), d.trade(), d.upiId(), "DUPLICATE COPY 2");
        try (var pdf = Loader.loadPDF(SalesBillPdf.render(copy))) {
            assertThat(new PDFTextStripper().getText(pdf).split("DUPLICATE COPY 2", -1)).hasSize(pdf.getNumberOfPages() + 1);
        }
    }

    @Test
    void everyBlockIsFilled() throws IOException {
        try (var pdf = Loader.loadPDF(SalesBillPdf.render(data(7, "0.00", "2078.00")))) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
            assertThat(new PDFTextStripper().getText(pdf)).contains("SAMPLE DISTRIBUTORS", "33ABCDE1234F1Z5", "SAMPLE/OUR/21B", "TAX INVOICE", "1 / 1",
                    "Customer code: 10001", "SAMPLE RETAIL MEDICALS", "600001", "9000000001", "SAMPLE/DL/21", "INV/1001", "25/12/2026", "24/01/2027",
                    "Sample Agent", "9000000002", "Sample Lorry Service, TN01AB1234", "LR77", "BATCH00001", "07/28", "JOH", "10'S", "256.50", "3004",
                    "Total Qty: 195", "Total Items: 7", "GST-5%", "GST-40%", "49.48", "98.96", "0.24", "2078.00", "Total Outstandings: 163867.99",
                    "Due bills: 69", "Rupees Two Thousand Seventy Eight Only", "SAMPLE BANK", "UPI: shop@samplebank", "Authorised Signatory",
                    "Subject to local jurisdiction");
        }
    }

    @Test
    void aLongInvoiceRunsOnWithItsTotalsOnTheLastPageOnly() throws IOException {
        try (var pdf = Loader.loadPDF(SalesBillPdf.render(data(70, "100.00", "1978.00")))) {
            int pages = pdf.getNumberOfPages();
            assertThat(pages).isGreaterThan(1);
            var first = new PDFTextStripper();
            first.setEndPage(1);
            assertThat(first.getText(pdf)).contains("1 / " + pages, "Continued on page 2").doesNotContain("Net Amount");
            var last = new PDFTextStripper();
            last.setStartPage(pages);
            assertThat(last.getText(pdf)).contains("Net Amount", "2078.00", "Less credit notes 100.00, payable 1978.00");
        }
    }

    @Test
    void theMakerIsShortenedToThreeLetters() {
        assertThat(TradeInvoiceFacts.shortMaker("Sun Pharma")).isEqualTo("SUN");
        assertThat(TradeInvoiceFacts.shortMaker("Dr. X")).isEqualTo("DRX");
        assertThat(TradeInvoiceFacts.shortMaker(" .. ")).isNull();
        assertThat(TradeInvoiceFacts.shortMaker(null)).isNull();
    }
}

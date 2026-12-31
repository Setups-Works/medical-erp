package com.setupsworks.marunthagam.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceCustomerResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailTotalsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintLetterheadResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTaxRowResponse;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

class SalesBillPdfTest {

    @Test
    void aFirmThatMayNotCollectGstIsTitledByItsRegistration() throws IOException {
        String statement = "Composition taxable person, not eligible to collect tax on supplies";
        try (var pdf = Loader.loadPDF(SalesBillPdf.render(untaxed("33ABCDE1234F1Z5", true, statement)))) {
            assertThat(new PDFTextStripper().getText(pdf)).contains("BILL OF SUPPLY", statement).doesNotContain("TAX INVOICE");
        }
        assertThat(SalesBillPdf.title(untaxed(null, false, null))).isEqualTo("INVOICE");
    }

    private static SalesBillPdf.Data untaxed(String gstin, boolean composition, String statement) {
        var totals = new SalesInvoiceDetailTotalsResponse("100.00", "0.00", "100.00", "0.00", "0.00", "0.00", "0.00", "0.00", "0.00", "100.00");
        var invoice = new SalesInvoiceDetailResponse(UUID.randomUUID(), "INV/26-27/000002", LocalDate.of(2026, 12, 24), UUID.randomUUID(),
                "Main", UUID.randomUUID(), "Care", "POSTED", "RETAIL", null, "Cash", "A4", composition, true, "0.00", "0.00",
                "0.00", "0.00", null, null, null, null, null, null, List.of(), totals, null, null, null, null, 0, List.of(), null);
        return new SalesBillPdf.Data(invoice,
                new SalesPrintLetterheadResponse("Care Medicals", "Care Medicals", gstin, "1 Main Road", null, null, null, null, statement),
                List.of("MRP"), null, null, null, null, List.of(), null, false, null, null);
    }

    @Test
    void showsTheStoredFiguresAndRunsOnToAnotherPage() throws IOException {
        var lines = IntStream.rangeClosed(1, 60).mapToObj(n -> new SalesInvoiceLineResponse(UUID.randomUUID(), n, UUID.randomUUID(),
                "Paracetamol 500 " + n, "B" + n, LocalDate.of(2028, 1, 31), "2.00", "0.00", "25.00", "22.50", "0.00",
                "0.00", "12.00", "40.18", "2.41", "2.41", "0.00", "45.00", "3004")).toList();
        var totals = new SalesInvoiceDetailTotalsResponse("2700.00", "0.00", "2410.80", "144.60", "144.60", "0.00", "0.00", "289.20", "0.00",
                "2700.00");
        var invoice = new SalesInvoiceDetailResponse(UUID.randomUUID(), "INV/26-27/000001", LocalDate.of(2026, 12, 24), UUID.randomUUID(),
                "Main", UUID.randomUUID(), "Care", "POSTED", "RETAIL", new SalesInvoiceCustomerResponse(null, "Asha \u0BA4", null), "Cash",
                "A4", false, false, "0.00", "0.00", "0.00", "0.00", null, null, null, null, null, null, lines, totals, null,
                null, null, null, 0, List.of(), null);
        var data = new SalesBillPdf.Data(invoice,
                new SalesPrintLetterheadResponse("Care Medicals Pvt Ltd", "Care Medicals", "33ABCDE1234F1Z5", "1 Main Road", null, null, null, null, null),
                List.of("MRP", "BATCH_EXPIRY", "TAX_SUMMARY", "TERMS"), null, "Goods once sold are not returned.", null, null,
                List.of(new SalesPrintTaxRowResponse("12.00", "2410.8000", "144.6000", "144.6000", "0.0000")), null, false, null, null);

        try (var pdf = Loader.loadPDF(SalesBillPdf.render(data))) {
            String text = new PDFTextStripper().getText(pdf);
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            assertThat(text).contains("TAX INVOICE", "INV/26-27/000001", "Care Medicals", "Paracetamol 500 60", "2700.00",
                    "Rupees Two Thousand Seven Hundred Only", "Goods once sold are not returned.", "Asha ?");
        }
    }
}

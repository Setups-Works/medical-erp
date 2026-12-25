package com.setupsworks.marunthagam.modules.sales.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.BillDocuments;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceStore;
import com.setupsworks.marunthagam.modules.sales.repository.SalesPrintStore;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The bill as a PDF, to go with a message about it. It is the customer's copy, not a reprint: it takes no copy number
 * and writes no print log.
 */
@Service
class SalesBillDocumentsService implements BillDocuments {

    private static final Logger log = LoggerFactory.getLogger(SalesBillDocumentsService.class);

    private final SalesInvoiceService invoices;
    private final SalesInvoiceStore invoiceStore;
    private final SalesPrintStore printStore;
    private final PrintDesignService designs;
    private final SettingsFacade settings;
    private final PracticeCompanies practice;
    private final TradeInvoiceFacts trade;

    SalesBillDocumentsService(SalesInvoiceService invoices, SalesInvoiceStore invoiceStore, SalesPrintStore printStore,
            PrintDesignService designs, SettingsFacade settings, PracticeCompanies practice,
            TradeInvoiceFacts trade) {
        this.trade = trade;
        this.invoices = invoices;
        this.invoiceStore = invoiceStore;
        this.printStore = printStore;
        this.designs = designs;
        this.settings = settings;
        this.practice = practice;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WhatsAppSender.Document> salesBill(UUID invoiceId) {
        UUID tenantId = TenantContext.requireTenantId();
        // Looked up first: a due that is not a sales bill (an opening balance, an interest note) has no PDF.
        var header = invoiceStore.find(tenantId, invoiceId).orElse(null);
        if (header == null || !"POSTED".equals(header.status())) {
            return Optional.empty();
        }
        try {
            var invoice = invoices.load(invoiceId);
            var letterhead = printStore.letterhead(tenantId, invoiceId).orElseThrow();
            var design = designs.effective("SALES_INVOICE");
            String terms = design.terms() == null || design.terms().isBlank() ? settings.text("invoice.terms")
                    : design.terms();
            var data = new SalesBillPdf.Data(invoice, letterhead, design.fields(), settings.text("invoice.header_lines"),
                    terms, settings.text("invoice.bank_details"), settings.text("invoice.declaration"),
                    SalesInvoicePrintService.taxSummary(invoice, trade.taxedCharges(tenantId, invoice)),
                    printStore.einvoice(tenantId, invoiceId).map(e -> e.irn()).orElse(null),
                    practice.isPractice(tenantId), trade.of(tenantId, invoice), settings.text("invoice.upi_id"));
            return Optional.of(new WhatsAppSender.Document(fileName(invoice.docNo()), SalesBillPdf.render(data)));
        } catch (RuntimeException e) {
            // The message still matters without its attachment.
            log.warn("Could not make the PDF of bill {}", invoiceId, e);
            return Optional.empty();
        }
    }

    static String fileName(String docNo) {
        return "Bill-" + docNo.replaceAll("[^A-Za-z0-9-]+", "-") + ".pdf";
    }
}

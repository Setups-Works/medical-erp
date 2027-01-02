package com.setupsworks.marunthagam.modules.sales.service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.notification.api.BillDocuments;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceStatus;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalesPrintLogRepository;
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
public class SalesBillDocumentsService implements BillDocuments {

    private static final Logger log = LoggerFactory.getLogger(SalesBillDocumentsService.class);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm").withZone(ZoneId.of("Asia/Kolkata"));

    private final SalesInvoiceService invoices;
    private final SalesInvoiceRepository invoiceRows;
    private final SalesInvoicePrintService prints;
    private final PrintDesignService designs;
    private final SettingsFacade settings;
    private final PracticeCompanies practice;
    private final TradeInvoiceFacts trade;
    private final SalesPrintLogRepository copies;

    SalesBillDocumentsService(SalesInvoiceService invoices, SalesInvoiceRepository invoiceRows, SalesInvoicePrintService prints,
            PrintDesignService designs, SettingsFacade settings, PracticeCompanies practice,
            TradeInvoiceFacts trade, SalesPrintLogRepository copies) {
        this.copies = copies;
        this.trade = trade;
        this.invoices = invoices;
        this.invoiceRows = invoiceRows;
        this.prints = prints;
        this.designs = designs;
        this.settings = settings;
        this.practice = practice;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WhatsAppSender.Document> salesBill(UUID invoiceId) {
        UUID tenantId = TenantContext.requireTenantId();
        // Looked up first: a due that is not a sales bill (an opening balance, an interest note) has no PDF.
        var row = invoiceRows.findByTenantIdAndIdAndStatusNot(tenantId, invoiceId, SalesInvoiceStatus.DRAFT).orElse(null);
        if (row == null || row.getStatus() != SalesInvoiceStatus.POSTED) {
            return Optional.empty();
        }
        try {
            return Optional.of(make(tenantId, invoiceId, null));
        } catch (RuntimeException e) {
            // The message still matters without its attachment.
            log.warn("Could not make the PDF of bill {}", invoiceId, e);
            return Optional.empty();
        }
    }

    /**
     * The same PDF for a person to share or print. {@code copyNo}: the recorded print it is for; a second or later copy
     * says so on the paper, as on the web. Null is the customer's copy. Reading it records nothing.
     */
    @Transactional(readOnly = true)
    public WhatsAppSender.Document download(UUID invoiceId, Integer copyNo) {
        UUID tenantId = TenantContext.requireTenantId();
        var row = invoiceRows.findByTenantIdAndIdAndStatusNot(tenantId, invoiceId, SalesInvoiceStatus.DRAFT)
                .orElseThrow(SalesInvoicePrintService::notFound);
        if (row.getStatus() != SalesInvoiceStatus.POSTED) {
            throw SalesInvoicePrintService.notPosted();
        }
        String mark = copyNo == null ? null : copies.findCopy(tenantId, invoiceId, copyNo).map(SalesBillDocumentsService::mark)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_PRINT_COPY_NOT_FOUND",
                        "This copy wasn't printed. Print the invoice again."));
        return make(tenantId, invoiceId, mark);
    }

    /** Empty for the original. */
    private static String mark(SalesPrintLogRepository.PrintedCopy copy) {
        return copy.getCopyNo() < 2 ? "" : "DUPLICATE COPY " + copy.getCopyNo() + " - Reprinted by "
                + (copy.getPrintedByName() == null ? "staff" : copy.getPrintedByName()) + " on " + STAMP.format(copy.getPrintedAt());
    }

    private WhatsAppSender.Document make(UUID tenantId, UUID invoiceId, String copyMark) {
        var invoice = invoices.load(invoiceId);
        var letterhead = prints.letterhead(tenantId, invoiceId);
        var design = designs.effective("SALES_INVOICE");
        String terms = design.terms() == null || design.terms().isBlank() ? settings.text("invoice.terms")
                : design.terms();
        var einvoice = prints.einvoice(tenantId, invoiceId);
        var data = new SalesBillPdf.Data(invoice, letterhead, design.fields(), settings.text("invoice.header_lines"),
                terms, settings.text("invoice.bank_details"), settings.text("invoice.declaration"),
                SalesInvoicePrintService.taxSummary(invoice, trade.taxedCharges(tenantId, invoice)),
                einvoice == null ? null : einvoice.irn(),
                practice.isPractice(tenantId), trade.of(tenantId, invoice), settings.text("invoice.upi_id"), copyMark);
        return new WhatsAppSender.Document(fileName(invoice.docNo()), SalesBillPdf.render(data));
    }

    static String fileName(String docNo) {
        return "Bill-" + docNo.replaceAll("[^A-Za-z0-9-]+", "-") + ".pdf";
    }
}

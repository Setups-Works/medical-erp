package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceCharge;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SalesPrintLog;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesLabelPrintRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesPrintRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceVerificationResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintCopyResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintEInvoiceResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintLetterheadResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintResultResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTaxRowResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintViewResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintWordingResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesPrintMapper;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReferenceRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalesPrintLogRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bill reprint (/sales/invoices/{id}/print; POS-10 print templates, POS-25 verification QR, POS-27 duplicate marking).
 *
 * <p>Rules this task set itself (internal bookkeeping, no statutory source; decided, nothing waits):
 * <ul>
 * <li>Only a POSTED invoice is printed here. A cancelled one is reversed by its credit note and is not reprinted.</li>
 * <li>Every print writes one insert-only {@code sales_print_log} row. Copy 1 is the original; copy 2 onwards says
 * "Duplicate copy" with its number, who printed it and when. Copy numbers are given one after the other under a lock
 * on the invoice row, so two people printing at once never share a number.</li>
 * <li>The template is one of the tenant's active print templates, free to choose on each print (a 3-inch roll at the
 * counter, A4 for the customer's accountant); the invoice's own template is only the suggestion.</li>
 * <li>A retried request (same Idempotency-Key, same person) returns the copy it already made, not a second reprint.</li>
 * <li>The QR carries a random 128-bit token set at the first print. The public verification answer is number, date,
 * status, total, shop and company: no customer, medicine or patient data.</li>
 * <li>A bill made in a practice company (AUT-12) says so on the paper and is never confirmed by the QR.</li>
 * </ul>
 */
@Service
public class SalesInvoicePrintService {

    static final int HISTORY_LIMIT = 20;
    private static final Pattern TOKEN = Pattern.compile("^[0-9a-f]{32}$");

    private final SalesInvoiceService invoices;
    private final SalesInvoiceRepository invoiceRows;
    private final InvoiceReadRepository reads;
    private final InvoiceReferenceRepository references;
    private final SalesPrintLogRepository prints;
    private final SalesPrintMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;
    private final SettingsFacade settings;
    private final PrintDesignService designs;
    private final PracticeCompanies practice;
    private final TradeInvoiceFacts trade;
    private final BluetoothPrinterProperties bluetoothPrinter;
    private final SalesPrintProperties properties;

    SalesInvoicePrintService(SalesInvoiceService invoices, SalesInvoiceRepository invoiceRows, InvoiceReadRepository reads,
            InvoiceReferenceRepository references, SalesPrintLogRepository prints, SalesPrintMapper mapper,
            AuditRecorder audit, Clock clock, SettingsFacade settings, PrintDesignService designs,
            PracticeCompanies practice, TradeInvoiceFacts trade, BluetoothPrinterProperties bluetoothPrinter, SalesPrintProperties properties) {
        this.properties = properties;
        this.bluetoothPrinter = bluetoothPrinter;
        this.trade = trade;
        this.practice = practice;
        this.designs = designs;
        this.invoices = invoices;
        this.invoiceRows = invoiceRows;
        this.reads = reads;
        this.references = references;
        this.prints = prints;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public SalesPrintViewResponse view(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesInvoiceDetailResponse inv = invoices.load(id);
        if (!"POSTED".equals(inv.status())) {
            throw notPosted();
        }
        SalesPrintLetterheadResponse l = letterhead(tenantId, id);
        SalesInvoice invoice = invoiceRows.findByTenantIdAndIdAndStatusNot(tenantId, id, SalesInvoiceStatus.DRAFT).orElseThrow(SalesInvoicePrintService::notFound);
        List<SalesPrintCopyResponse> history = prints.findLatest(tenantId, id, HISTORY_LIMIT).stream().map(mapper::toCopy).toList();
        int last = prints.findLastCopyNo(tenantId, id);
        SalesPrintWordingResponse wording = new SalesPrintWordingResponse(settings.text("invoice.header_lines"), settings.text("invoice.terms"),
                settings.text("invoice.bank_details"), settings.text("invoice.declaration"));
        return new SalesPrintViewResponse(inv, l, wording, upiUri(settings.text("invoice.upi_id"), l.companyName(), inv), einvoice(tenantId, id),
                designs.effective("SALES_INVOICE"), invoices.printTemplates(), inv.printTemplate(), invoice.getVerifyToken(), last, last + 1,
                taxSummary(inv, trade.taxedCharges(tenantId, inv)), history, practice.isPractice(tenantId), trade.of(tenantId, inv), bluetoothPrinter.response(), properties.webAddress());
    }

    SalesPrintLetterheadResponse letterhead(UUID tenantId, UUID id) {
        return reads.findLetterhead(tenantId, id).map(mapper::toLetterhead).orElseThrow(SalesInvoicePrintService::notFound);
    }

    /** What the portal answered; null until the invoice has an IRN, and after it was cancelled. */
    SalesPrintEInvoiceResponse einvoice(UUID tenantId, UUID id) {
        return reads.findFacts(tenantId, id).filter(f -> f.getIrn() != null && f.getCancelledAt() == null).map(mapper::toEInvoice).orElse(null);
    }

    /** Dosage labels (INV-21): an audit entry only, so no health information about a patient is kept. */
    @Transactional
    public void labelsPrinted(UUID id, SalesLabelPrintRequest in) {
        List<Integer> lineNos = in.lineNos();
        SalesInvoiceDetailResponse inv = invoices.load(id);
        if (!"POSTED".equals(inv.status())) {
            throw notPosted();
        }
        List<Integer> known = inv.lines().stream().map(SalesInvoiceLineResponse::lineNo).toList();
        if (!known.containsAll(lineNos)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_LABEL_LINE_UNKNOWN",
                    "That medicine is not on this bill.");
        }
        audit.record(AuditEvent.of(AuditAction.PRINT, AuditEntity.SALES_INVOICE, id,
                "Printed " + lineNos.size() + " dosage label(s) for sales invoice " + inv.docNo()));
    }

    @Transactional
    public SalesPrintResultResponse print(UUID id, SalesPrintRequest in, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null && userId != null) {
            var done = prints.findByKey(tenantId, userId, idempotencyKey);
            if (done.isPresent()) {
                String token = invoiceRows.findByTenantIdAndIdAndStatusNot(tenantId, id, SalesInvoiceStatus.DRAFT).map(SalesInvoice::getVerifyToken).orElse(null);
                return new SalesPrintResultResponse(mapper.toCopy(done.get()), token, prints.findLastCopyNo(tenantId, id), true);
            }
        }
        // Locked, so two prints of one bill take copy numbers one after the other.
        SalesInvoice invoice = invoiceRows.findForUpdate(tenantId, id).filter(i -> i.getStatus() != SalesInvoiceStatus.DRAFT)
                .orElseThrow(SalesInvoicePrintService::notFound);
        if (invoice.getStatus() != SalesInvoiceStatus.POSTED) {
            throw notPosted();
        }
        String code = in.template().trim().toUpperCase(Locale.ROOT);
        if (!references.existsByTenantIdAndCodeAndActiveTrue(tenantId, code)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_PRINT_TEMPLATE_INVALID", "Choose one of the print layouts shown.")
                    .setProperty("field", "template");
        }
        String token = invoice.verifyToken(UUID.randomUUID().toString().replace("-", ""));
        int copyNo = prints.findLastCopyNo(tenantId, id) + 1;
        prints.saveAndFlush(new SalesPrintLog(invoice, copyNo, code, idempotencyKey, userId, clock.instant()));
        audit.record(AuditEvent.of(AuditAction.PRINT, AuditEntity.SALES_INVOICE, id,
                copyNo == 1 ? "Printed sales invoice " + invoice.getDocNo() + " (original, " + code + ")"
                        : "Reprinted sales invoice " + invoice.getDocNo() + " (duplicate copy " + copyNo + ", " + code + ")"));
        return new SalesPrintResultResponse(mapper.toCopy(prints.findLatest(tenantId, id, 1).getFirst()), token, copyNo, false);
    }

    /**
     * Public, no sign-in: the QR's token decides which invoice. Same answer for unknown, malformed and draft. Not
     * transactional on purpose: the connection must be taken inside the system scope (RLS bypass), not before it.
     */
    public SalesInvoiceVerificationResponse verify(String token) {
        if (token == null || !TOKEN.matcher(token).matches()) {
            throw verifyNotFound();
        }
        return TenantContext.callAsSystem(() -> reads.findVerified(token)).map(mapper::toVerification)
                .orElseThrow(SalesInvoicePrintService::verifyNotFound);
    }

    private static final int SCALE = 4;

    /**
     * The payment link inside the bill's UPI QR: {@code upi://pay?pa=<id>&pn=<shop>&am=<total>&cu=INR&tr=<bill no>&tn=<bill no>}
     * (NPCI's UPI linking specification). Empty setting or a total of zero: no QR. The total is the bill's exact
     * rounded net, written with two decimals.
     */
    static String upiUri(String upiId, String payee, SalesInvoiceDetailResponse inv) {
        if (upiId == null || upiId.isBlank() || inv.totals() == null) {
            return null;
        }
        BigDecimal net = new BigDecimal(inv.totals().net());
        if (net.signum() <= 0) {
            return null;
        }
        return "upi://pay?pa=" + enc(upiId.trim()) + "&pn=" + enc(payee) + "&am="
                + net.setScale(2, RoundingMode.HALF_UP).toPlainString() + "&cu=INR&tr=" + enc(inv.docNo())
                + "&tn=" + enc(inv.docNo());
    }

    private static String enc(String v) {
        return java.net.URLEncoder.encode(v == null ? "" : v, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
    }

    /**
     * Lines and taxed charges (freight and the like) grouped by GST rate, lowest rate first, so the table adds up to the
     * invoice's tax. Amounts are added as BigDecimal, never as doubles.
     */
    static List<SalesPrintTaxRowResponse> taxSummary(SalesInvoiceDetailResponse inv, List<InvoiceCharge.Billed> taxedCharges) {
        Map<BigDecimal, BigDecimal[]> byRate = new java.util.TreeMap<>();
        for (var l : inv.lines()) {
            addTax(byRate, l.gstRate(), l.taxable(), l.cgst(), l.sgst(), l.igst());
        }
        if (inv.counter() != null && inv.counter().services() != null) {
            for (var service : inv.counter().services()) {
                addTax(byRate, service.gstRate(), service.taxable(), service.cgst(), service.sgst(), service.igst());
            }
        }
        boolean interState = new BigDecimal(inv.totals().igst()).signum() != 0;
        for (var c : taxedCharges) {
            // The same halves as when the invoice was made.
            BigDecimal half = interState ? BigDecimal.ZERO
                    : c.gstAmount().divide(new BigDecimal("2"), SCALE, RoundingMode.HALF_UP);
            addTax(byRate, c.gstRate().toPlainString(), c.amount().toPlainString(), half.toPlainString(),
                    interState ? "0" : c.gstAmount().subtract(half).toPlainString(), interState ? c.gstAmount().toPlainString() : "0");
        }
        return byRate.entrySet().stream().map(e -> new SalesPrintTaxRowResponse(
                e.getKey().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                e.getValue()[0].setScale(SCALE, RoundingMode.HALF_UP).toPlainString(),
                e.getValue()[1].setScale(SCALE, RoundingMode.HALF_UP).toPlainString(),
                e.getValue()[2].setScale(SCALE, RoundingMode.HALF_UP).toPlainString(),
                e.getValue()[3].setScale(SCALE, RoundingMode.HALF_UP).toPlainString())).toList();
    }

    private static void addTax(Map<BigDecimal, BigDecimal[]> byRate, String rate,
            String... amounts) {
        BigDecimal[] sums = byRate.computeIfAbsent(new BigDecimal(rate),
                r -> new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO });
        for (int i = 0; i < amounts.length; i++) {
            sums[i] = sums[i].add(new BigDecimal(amounts[i]));
        }
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_INVOICE_NOT_FOUND", "This invoice doesn't exist.");
    }

    static MarunthagamException notPosted() {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_PRINT_NOT_POSTED",
                "Only a posted invoice can be printed. A cancelled invoice is reversed by its credit note.");
    }

    private static MarunthagamException verifyNotFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_VERIFICATION_NOT_FOUND",
                "We could not find an invoice for this code.");
    }
}

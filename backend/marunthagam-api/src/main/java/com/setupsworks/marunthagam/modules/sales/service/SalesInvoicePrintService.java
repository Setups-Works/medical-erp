package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.dto.response.PrintDesignResponse;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceStore;
import com.setupsworks.marunthagam.modules.sales.repository.SalesPrintStore;
import com.setupsworks.marunthagam.modules.sales.repository.SalesPrintStore.Letterhead;
import com.setupsworks.marunthagam.modules.sales.repository.SalesPrintStore.PrintRow;
import com.setupsworks.marunthagam.modules.sales.repository.WholesaleInvoiceStore;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoiceService.InvoiceDetail;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoiceService.PrintTemplateOption;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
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

    public static final String PRINT = "sales.invoice.print";
    static final int HISTORY_LIMIT = 20;
    private static final Pattern TOKEN = Pattern.compile("^[0-9a-f]{32}$");

    @Schema(name = "SalesPrintCopy")
    public record PrintCopy(int copyNo, boolean duplicate, String template, UUID printedBy, String printedByName,
            Instant printedAt) {}

    @Schema(name = "SalesPrintLetterhead")
    /** {@code billStatement}: what the law makes a composition dealer print on a bill of supply; null on any other bill. */
    public record PrintLetterhead(String companyName, String tradeName, String gstin, String companyAddress,
            String companyPhone, String companyEmail, String branchAddress, String branchPhone, String billStatement) {}

    /** One row of the GST summary a printed bill carries: the lines of one rate added up (exact decimals, in Java). */
    @Schema(name = "SalesPrintTaxRow")
    public record TaxRow(String gstRate, String taxable, String cgst, String sgst, String igst) {}

    /** The wording the business set in Settings (group Printing): header lines, terms, bank details, declaration. */
    @Schema(name = "SalesPrintWording")
    public record PrintWording(String headerLines, String terms, String bankDetails, String declaration) {}

    /** What the government's invoice portal returned (WHS-06). Null until the invoice has an IRN. */
    @Schema(name = "SalesPrintEInvoice")
    public record PrintEInvoice(String irn, String ackNo, Instant ackAt, String signedQr) {}

    /** {@code trade}: what the wholesale paper adds (DOC-07); null on a retail bill. */
    @Schema(name = "SalesPrintView")
    public record PrintView(InvoiceDetail invoice, PrintLetterhead letterhead, PrintWording wording, String upiUri,
            PrintEInvoice einvoice, PrintDesignResponse design, List<PrintTemplateOption> templates, String suggestedTemplate, String verifyToken,
            int printCount, int nextCopyNo, List<TaxRow> taxSummary, List<PrintCopy> history, boolean practice,
            TradeInvoiceFacts.Trade trade) {}

    @Schema(name = "SalesPrintResult")
    public record PrintResult(PrintCopy copy, String verifyToken, int printCount, boolean replayed) {}

    @Schema(name = "SalesInvoiceVerification")
    public record Verification(String docNo, LocalDate docDate, String status, String net, String branchName,
            String companyName) {}

    private final SalesInvoiceService invoices;
    private final SalesInvoiceStore invoiceStore;
    private final SalesPrintStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final SettingsFacade settings;
    private final PrintDesignService designs;
    private final PracticeCompanies practice;
    private final TradeInvoiceFacts trade;

    SalesInvoicePrintService(SalesInvoiceService invoices, SalesInvoiceStore invoiceStore, SalesPrintStore store,
            PermissionChecker permissions, AuditRecorder audit, Clock clock, SettingsFacade settings, PrintDesignService designs,
            PracticeCompanies practice, TradeInvoiceFacts trade) {
        this.trade = trade;
        this.practice = practice;
        this.designs = designs;
        this.invoices = invoices;
        this.invoiceStore = invoiceStore;
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public PrintView view(UUID id) {
        permissions.require(PRINT);
        UUID tenantId = TenantContext.requireTenantId();
        InvoiceDetail inv = invoices.load(id);
        if (!"POSTED".equals(inv.status())) {
            throw notPosted();
        }
        Letterhead l = store.letterhead(tenantId, id).orElseThrow(SalesInvoicePrintService::notFound);
        List<PrintCopy> history = store.history(tenantId, id, HISTORY_LIMIT).stream()
                .map(SalesInvoicePrintService::copy).toList();
        int last = store.lastCopyNo(tenantId, id);
        String token = store.token(tenantId, id);
        PrintWording wording = new PrintWording(settings.text("invoice.header_lines"), settings.text("invoice.terms"),
                settings.text("invoice.bank_details"), settings.text("invoice.declaration"));
        PrintEInvoice einv = store.einvoice(tenantId, id)
                .map(e -> new PrintEInvoice(e.irn(), e.ackNo(), e.ackAt(), e.signedQr())).orElse(null);
        return new PrintView(inv, letterhead(l), wording, upiUri(settings.text("invoice.upi_id"), l.companyName(), inv),
                einv, designs.effective("SALES_INVOICE"), templates(tenantId), inv.printTemplate(), token, last, last + 1,
                taxSummary(inv, trade.taxedCharges(tenantId, inv)), history, practice.isPractice(tenantId), trade.of(tenantId, inv));
    }

    /** Dosage labels (INV-21): an audit entry only, so no health information about a patient is kept. */
    @Transactional
    public void labelsPrinted(UUID id, List<Integer> lineNos) {
        permissions.require(PRINT);
        InvoiceDetail inv = invoices.load(id);
        if (!"POSTED".equals(inv.status())) {
            throw notPosted();
        }
        List<Integer> known = inv.lines().stream().map(SalesInvoiceService.DetailLine::lineNo).toList();
        if (!known.containsAll(lineNos)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_LABEL_LINE_UNKNOWN",
                    "That medicine is not on this bill.");
        }
        audit.record(AuditEvent.of(AuditAction.PRINT, AuditEntity.SALES_INVOICE, id,
                "Printed " + lineNos.size() + " dosage label(s) for sales invoice " + inv.docNo()));
    }

    @Transactional
    public PrintResult print(UUID id, String template, UUID idempotencyKey) {
        permissions.require(PRINT);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null && userId != null) {
            Optional<PrintRow> done = store.findByKey(tenantId, userId, idempotencyKey);
            if (done.isPresent()) {
                String token = store.token(tenantId, id);
                return new PrintResult(copy(done.get()), token, store.lastCopyNo(tenantId, id), true);
            }
        }
        var inv = store.lockInvoice(tenantId, id).orElseThrow(SalesInvoicePrintService::notFound);
        if (!"POSTED".equals(inv.status())) {
            throw notPosted();
        }
        String code = template == null ? "" : template.trim().toUpperCase(java.util.Locale.ROOT);
        if (!invoiceStore.templateExists(tenantId, code)) {
            MarunthagamException e = new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_PRINT_TEMPLATE_INVALID",
                    "Choose one of the print layouts shown.");
            e.setProperty("field", "template");
            throw e;
        }
        String token = inv.verifyToken();
        if (token == null) {
            token = UUID.randomUUID().toString().replace("-", "");
            store.setToken(tenantId, id, token);
        }
        int copyNo = store.lastCopyNo(tenantId, id) + 1;
        Instant now = clock.instant();
        store.insert(tenantId, Uuids.v7(), inv.branchId(), id, copyNo, code, userId, idempotencyKey, now);
        String docNo = invoices.load(id).docNo();
        audit.record(AuditEvent.of(AuditAction.PRINT, AuditEntity.SALES_INVOICE, id,
                copyNo == 1 ? "Printed sales invoice " + docNo + " (original, " + code + ")"
                        : "Reprinted sales invoice " + docNo + " (duplicate copy " + copyNo + ", " + code + ")"));
        PrintCopy c = copy(store.copy(tenantId, id, copyNo).orElseThrow());
        return new PrintResult(c, token, copyNo, false);
    }

    /**
     * Public, no sign-in: the QR's token decides which invoice. Same answer for unknown, malformed and draft. Not
     * transactional on purpose: the connection must be taken inside the system scope (RLS bypass), not before it.
     */
    public Verification verify(String token) {
        if (token == null || !TOKEN.matcher(token).matches()) {
            throw verifyNotFound();
        }
        return TenantContext.callAsSystem(() -> store.verify(token)
                .map(v -> new Verification(v.docNo(), v.docDate(), v.status(), v.net().setScale(4, java.math.RoundingMode.HALF_UP).toPlainString(),
                        v.branchName(), v.companyName()))
                .orElseThrow(SalesInvoicePrintService::verifyNotFound));
    }

    private static final int SCALE = 4;

    /**
     * The payment link inside the bill's UPI QR: {@code upi://pay?pa=<id>&pn=<shop>&am=<total>&cu=INR&tr=<bill no>&tn=<bill no>}
     * (NPCI's UPI linking specification). Empty setting or a total of zero: no QR. The total is the bill's exact
     * rounded net, written with two decimals.
     */
    static String upiUri(String upiId, String payee, InvoiceDetail inv) {
        if (upiId == null || upiId.isBlank() || inv.totals() == null) {
            return null;
        }
        java.math.BigDecimal net = new java.math.BigDecimal(inv.totals().net());
        if (net.signum() <= 0) {
            return null;
        }
        return "upi://pay?pa=" + enc(upiId.trim()) + "&pn=" + enc(payee) + "&am="
                + net.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + "&cu=INR&tr=" + enc(inv.docNo())
                + "&tn=" + enc(inv.docNo());
    }

    private static String enc(String v) {
        return java.net.URLEncoder.encode(v == null ? "" : v, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
    }

    /**
     * Lines and taxed charges (freight and the like) grouped by GST rate, lowest rate first, so the table adds up to the
     * invoice's tax. Amounts are added as BigDecimal, never as doubles.
     */
    static List<TaxRow> taxSummary(InvoiceDetail inv, List<WholesaleInvoiceStore.Charge> taxedCharges) {
        java.util.Map<java.math.BigDecimal, java.math.BigDecimal[]> byRate = new java.util.TreeMap<>();
        for (var l : inv.lines()) {
            addTax(byRate, l.gstRate(), l.taxable(), l.cgst(), l.sgst(), l.igst());
        }
        if (inv.counter() != null && inv.counter().services() != null) {
            for (var service : inv.counter().services()) {
                addTax(byRate, service.gstRate(), service.taxable(), service.cgst(), service.sgst(), service.igst());
            }
        }
        boolean interState = new java.math.BigDecimal(inv.totals().igst()).signum() != 0;
        for (var c : taxedCharges) {
            // The same halves as when the invoice was made.
            java.math.BigDecimal half = interState ? java.math.BigDecimal.ZERO
                    : c.gstAmount().divide(new java.math.BigDecimal("2"), SCALE, java.math.RoundingMode.HALF_UP);
            addTax(byRate, c.gstRate().toPlainString(), c.amount().toPlainString(), half.toPlainString(),
                    interState ? "0" : c.gstAmount().subtract(half).toPlainString(), interState ? c.gstAmount().toPlainString() : "0");
        }
        return byRate.entrySet().stream().map(e -> new TaxRow(
                e.getKey().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                e.getValue()[0].setScale(SCALE, java.math.RoundingMode.HALF_UP).toPlainString(),
                e.getValue()[1].setScale(SCALE, java.math.RoundingMode.HALF_UP).toPlainString(),
                e.getValue()[2].setScale(SCALE, java.math.RoundingMode.HALF_UP).toPlainString(),
                e.getValue()[3].setScale(SCALE, java.math.RoundingMode.HALF_UP).toPlainString())).toList();
    }

    private static void addTax(java.util.Map<java.math.BigDecimal, java.math.BigDecimal[]> byRate, String rate,
            String... amounts) {
        java.math.BigDecimal[] sums = byRate.computeIfAbsent(new java.math.BigDecimal(rate),
                r -> new java.math.BigDecimal[] { java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO,
                        java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO });
        for (int i = 0; i < amounts.length; i++) {
            sums[i] = sums[i].add(new java.math.BigDecimal(amounts[i]));
        }
    }

    private List<PrintTemplateOption> templates(UUID tenantId) {
        return invoiceStore.printTemplates(tenantId).stream()
                .map(t -> new PrintTemplateOption(t.code(), t.name(), t.paperSize())).toList();
    }

    private static PrintLetterhead letterhead(Letterhead l) {
        return new PrintLetterhead(l.companyName(), l.tradeName(), l.gstin(), l.companyAddress(), l.companyPhone(),
                l.companyEmail(), l.branchAddress(), l.branchPhone(), l.billStatement());
    }

    private static PrintCopy copy(PrintRow r) {
        return new PrintCopy(r.copyNo(), r.copyNo() > 1, r.template(), r.printedBy(), r.printedByName(), r.printedAt());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_INVOICE_NOT_FOUND", "This invoice doesn't exist.");
    }

    private static MarunthagamException notPosted() {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_PRINT_NOT_POSTED",
                "Only a posted invoice can be printed. A cancelled invoice is reversed by its credit note.");
    }

    private static MarunthagamException verifyNotFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_VERIFICATION_NOT_FOUND",
                "We could not find an invoice for this code.");
    }
}

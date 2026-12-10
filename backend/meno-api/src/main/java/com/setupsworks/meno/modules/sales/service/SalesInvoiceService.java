package com.setupsworks.meno.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.sales.domain.SalesInvoiceRules;
import com.setupsworks.meno.modules.sales.domain.SalesInvoiceRules.StatusFilter;
import com.setupsworks.meno.modules.sales.repository.SalesInvoiceStore;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales invoices (POS-20, /sales/invoices), read side only: the list. POS billing, posting, credit notes and
 * printing are not built, so no invoice can exist yet and in practice the list is empty.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>Drafts are never listed. ALL means posted and cancelled.</li>
 * <li>The summary covers the whole filtered set, not just the page. {@code netTotal} leaves cancelled invoices out
 * (a cancelled invoice is reversed by its credit note); {@code invoiceCount} counts them.</li>
 * <li>Invoices of every branch of the tenant are listed, with the branch (no user-branch scoping of reads yet).</li>
 * <li>The search matches the document number, the customer's name and the customer's GSTIN.</li>
 * <li>From / to are on the invoice date (an India business day); both given, they may cover at most
 * {@code meno.sales.invoice-max-range-days} days.</li>
 * <li>A branch or customer that is not the tenant's is a 404, not an empty list.</li>
 * </ul>
 */
@Service
public class SalesInvoiceService {

    public static final String VIEW = "sales.invoice.view";
    /** Money is shown at the stored scale: numeric(18,4). */
    static final int MONEY_SCALE = 4;

    /** The things a person will be able to do with an invoice. None is built yet, and the API says so. */
    public enum ActionKey {
        REPRINT("Reprinting needs the print layouts, which are not built yet."),
        SHARE("Sharing an invoice is not built yet."),
        CANCEL("Cancelling an invoice needs credit notes, which are not built yet.");

        private final String reason;

        ActionKey(String reason) {
            this.reason = reason;
        }
    }

    /** Actions of the details page. Share is split by channel (POS-11 WhatsApp and SMS). None is built yet. */
    public enum DetailActionKey {
        REPRINT("Reprinting needs the print layouts, which are not built yet."),
        SHARE_WHATSAPP("Sharing on WhatsApp needs a WhatsApp provider, which is not set up yet."),
        SHARE_SMS("Sharing by SMS needs an SMS provider, which is not set up yet."),
        CANCEL("Cancelling an invoice needs credit notes, which are not built yet.");

        private final String reason;

        DetailActionKey(String reason) {
            this.reason = reason;
        }
    }

    private final SalesInvoiceStore store;
    private final PermissionChecker permissions;
    private final SalesProperties properties;

    SalesInvoiceService(SalesInvoiceStore store, PermissionChecker permissions, SalesProperties properties) {
        this.store = store;
        this.permissions = permissions;
        this.properties = properties;
    }

    @Schema(name = "SalesInvoiceSummary")
    public record InvoiceSummary(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName,
            String customerName, String customerGstin, UUID partyId, String status, long lineCount, String gross,
            String discount, String taxable, String tax, String roundOff, String net, Instant postedAt) {
    }

    @Schema(name = "SalesInvoiceTotals")
    public record Totals(long invoiceCount, String netTotal, long cancelledCount) {
    }

    @Schema(name = "SalesInvoiceAction")
    public record Action(ActionKey key, boolean available, String reason) {
    }

    /** API_GUIDELINES.md page envelope plus the summary of the whole filtered set and the (not built) actions. */
    @Schema(name = "SalesInvoicePage")
    public record InvoicePage(List<InvoiceSummary> items, int page, int size, long totalItems, int totalPages,
            Totals summary, List<Action> actions) {
    }

    @Schema(name = "SalesInvoiceDetailCustomer")
    public record DetailCustomer(UUID partyId, String name, String gstin) {
    }

    @Schema(name = "SalesInvoiceDetailLine")
    public record DetailLine(UUID id, int lineNo, UUID itemId, String itemName, String batchNo, LocalDate expiryDate,
            String qty, String freeQty, String mrp, String rate, String discountPct, String discount, String gstRate,
            String taxable, String cgst, String sgst, String igst, String lineTotal) {
    }

    /** {@code tax} = CGST + SGST + IGST + cess; {@code net} = grand total after round-off (same as the list). */
    @Schema(name = "SalesInvoiceDetailTotals")
    public record DetailTotals(String gross, String discount, String taxable, String cgst, String sgst, String igst,
            String cess, String tax, String roundOff, String net) {
    }

    @Schema(name = "SalesInvoiceDetailAction")
    public record DetailAction(DetailActionKey key, boolean available, String reason) {
    }

    @Schema(name = "SalesInvoiceDetail")
    public record InvoiceDetail(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName,
            UUID companyId, String companyName, String status, String saleType, DetailCustomer customer,
            String paymentMode, List<DetailLine> lines, DetailTotals totals, Instant postedAt, Instant cancelledAt,
            String cancelReason, String createdByName, long version, List<DetailAction> actions) {
    }

    public record Filters(String q, String status, UUID partyId, UUID branchId, LocalDate from, LocalDate to) {
    }

    @Transactional(readOnly = true)
    public InvoicePage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = SalesInvoiceRules.normaliseSearch(f.q());
        if (SalesInvoiceRules.searchTooShort(search)) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "SALES_SEARCH_TOO_SHORT",
                    "Type at least " + SalesInvoiceRules.MIN_SEARCH + " letters to search.").setProperty("field", "q");
        }
        StatusFilter status = f.status() == null || f.status().isBlank() ? StatusFilter.ALL
                : StatusFilter.parse(f.status()).orElseThrow(() -> new MenoException(HttpStatus.BAD_REQUEST,
                        "SALES_STATUS_INVALID", "Status must be one of " + Arrays.stream(StatusFilter.values())
                                .map(Enum::name).collect(Collectors.joining(", ")) + ".")
                        .setProperty("field", "status"));
        if (!SalesInvoiceRules.rangeValid(f.from(), f.to(), properties.invoiceMaxRangeDays())) {
            String message = f.from().isAfter(f.to()) ? "The 'from' date can't be after the 'to' date."
                    : "Pick a period of at most " + properties.invoiceMaxRangeDays() + " days.";
            throw new MenoException(HttpStatus.BAD_REQUEST, "SALES_DATE_RANGE_INVALID", message)
                    .setProperty("field", "from");
        }
        if (f.branchId() != null && !store.branchExists(tenantId, f.branchId())) {
            throw new MenoException(HttpStatus.NOT_FOUND, "SALES_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        if (f.partyId() != null && !store.customerExists(tenantId, f.partyId())) {
            throw new MenoException(HttpStatus.NOT_FOUND, "SALES_CUSTOMER_NOT_FOUND",
                    "This customer doesn't exist.");
        }
        SalesInvoiceStore.Filter filter = new SalesInvoiceStore.Filter(
                status == StatusFilter.ALL ? null : status.name(), f.partyId(), f.branchId(),
                search == null ? null : SalesInvoiceStore.likePattern(search), f.from(), f.to());
        SalesInvoiceStore.Summary sum = store.summary(tenantId, filter);
        long total = sum.invoiceCount();
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<InvoiceSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(SalesInvoiceService::summary)
                        .toList();
        return new InvoicePage(rows, page, size, total, (int) ((total + size - 1) / size),
                new Totals(total, money(sum.netTotal()), sum.cancelledCount()), actions());
    }

    /** One invoice with its lines. A draft, an unknown id and another tenant's id are all the same 404. */
    @Transactional(readOnly = true)
    public InvoiceDetail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        SalesInvoiceStore.Header h = store.find(tenantId, id).orElseThrow(() -> new MenoException(
                HttpStatus.NOT_FOUND, "SALES_INVOICE_NOT_FOUND", "This invoice doesn't exist."));
        List<DetailLine> lines = store.lines(tenantId, id).stream().map(SalesInvoiceService::detailLine).toList();
        BigDecimal tax = h.cgst().add(h.sgst()).add(h.igst()).add(h.cess());
        DetailTotals totals = new DetailTotals(money(h.gross()), money(h.discount()), money(h.taxable()),
                money(h.cgst()), money(h.sgst()), money(h.igst()), money(h.cess()), money(tax), money(h.roundOff()),
                money(h.net()));
        return new InvoiceDetail(h.id(), h.docNo(), h.docDate(), h.branchId(), h.branchName(), h.companyId(),
                h.companyName(), h.status(), h.saleType(),
                new DetailCustomer(h.partyId(), h.customerName(), h.customerGstin()), h.paymentModeLabel(), lines,
                totals, h.postedAt(), h.cancelledAt(), h.cancelReason(), h.createdByName(), h.version(),
                Arrays.stream(DetailActionKey.values()).map(k -> new DetailAction(k, false, k.reason)).toList());
    }

    private static DetailLine detailLine(SalesInvoiceStore.Line l) {
        return new DetailLine(l.id(), l.lineNo(), l.itemId(), l.itemName(), l.batchNo(), l.expiryDate(),
                money(l.qty()), money(l.freeQty()), l.mrp() == null ? null : money(l.mrp()), money(l.rate()),
                money(l.discountPct()), money(l.discount()), money(l.gstRate()), money(l.taxable()), money(l.cgst()),
                money(l.sgst()), money(l.igst()), money(l.lineTotal()));
    }

    private static List<Action> actions() {
        return Arrays.stream(ActionKey.values()).map(k -> new Action(k, false, k.reason)).toList();
    }

    private static InvoiceSummary summary(SalesInvoiceStore.Row r) {
        return new InvoiceSummary(r.id(), r.docNo(), r.docDate(), r.branchId(), r.branchName(), r.customerName(),
                r.customerGstin(), r.partyId(), r.status(), r.lineCount(), money(r.gross()), money(r.discount()),
                money(r.taxable()), money(r.tax()), money(r.roundOff()), money(r.net()), r.postedAt());
    }

    private static String money(BigDecimal v) {
        return v.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}

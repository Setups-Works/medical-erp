package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnStatus;
import com.setupsworks.marunthagam.modules.returns.repository.RateNoteStore;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPostStore;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore.Header;
import com.setupsworks.marunthagam.modules.sales.api.ReturnCredits;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales returns (RET-01, POS-12): the history ("Return management", /sales/returns), read side. Draft returns are
 * written by {@link SalesReturnDraftService} and {@link NoBillReturnService}, posted by {@link ReturnPostingService}.
 *
 * <p>Rules this task set itself (Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>All statuses are listed, drafts included (like purchase returns); the status filter narrows to one.</li>
 * <li>The summary covers the whole filtered set, not just the page: {@code returnCount}, {@code netTotal} (POSTED
 * returns only, the value refunded) and {@code draftCount}.</li>
 * <li>Returns of every branch of the tenant are listed, with the branch (no user-branch scoping of reads yet).</li>
 * <li>The search matches the return number, the customer's name and the invoice number.</li>
 * <li>A branch or customer that is not the tenant's is a 404, not an empty list.</li>
 * </ul>
 */
@Service
public class SalesReturnService {

    public static final String VIEW = "returns.sales.view";
    public static final String MANAGE = "returns.sales.manage";
    /** Money is shown at the stored scale: numeric(18,4). */
    static final int MONEY_SCALE = 4;

    /**
     * The things a person can do on this page. NEW_RETURN (a draft against a posted invoice) needs returns.sales.manage;
     * EXCHANGE is the same return settled by a credit for the next bill, so it also needs sales.bill.create.
     */
    public enum ActionKey {
        NEW_RETURN("You don't have permission to make a sales return."),
        EXCHANGE("You need permission to make sales returns and bills for an exchange.");

        private final String reason;

        ActionKey(String reason) {
            this.reason = reason;
        }
    }

    private final SalesReturnStore store;
    private final PermissionChecker permissions;
    private final SalesReturnProperties properties;

    private final RateNoteStore settlements;
    private final ReturnPostStore posted;
    private final ReturnCredits credits;
    private final SettingsFacade settings;
    private final ReturnBranches branches;

    SalesReturnService(SalesReturnStore store, PermissionChecker permissions, SalesReturnProperties properties,
            RateNoteStore settlements, ReturnPostStore posted, ReturnCredits credits, SettingsFacade settings, ReturnBranches branches) {
        this.branches = branches;
        this.settings = settings;
        this.posted = posted;
        this.credits = credits;
        this.settlements = settlements;
        this.store = store;
        this.permissions = permissions;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ what the screens receive (money as text)

    @Schema(name = "SalesReturnSummary")
    public record ReturnSummary(UUID id, String returnNo, LocalDate returnDate, UUID branchId, String branchName,
            String customerName, UUID partyId, UUID salesInvoiceId, String salesInvoiceNo, String status,
            String reasonCode, String reasonLabel, int lineCount, String net, Instant postedAt,
            @Schema(description = "Taken back without the bill") boolean noBill) {
    }

    @Schema(name = "SalesReturnTotals")
    public record Totals(long returnCount, String netTotal, long draftCount) {
    }

    @Schema(name = "SalesReturnAction")
    public record Action(ActionKey key, boolean available, String reason) {
    }

    /** API_GUIDELINES.md page envelope plus the summary of the whole filtered set and what the person can do. */
    @Schema(name = "SalesReturnPage")
    public record ReturnPage(List<ReturnSummary> items, int page, int size, long totalItems, int totalPages,
            Totals summary, List<Action> actions) {
    }

    @Schema(name = "SalesReturnInvoiceLink")
    public record InvoiceLink(UUID id, String docNo, LocalDate docDate) {
    }

    @Schema(name = "SalesReturnLine")
    public record ReturnLine(int lineNo, UUID salesLineId, UUID itemId, String itemName, UUID batchId,
            String batchNo, String qty, String rate, String gstRate, String taxable, String cgst, String sgst,
            String igst, String lineTotal, String restockState,
            @Schema(description = "SALEABLE, DAMAGED or EXPIRED once a pharmacist looked at it") String inspectionResult) {
    }

    @Schema(name = "SalesReturnDetail")
    public record ReturnDetail(UUID id, String returnNo, LocalDate returnDate, UUID branchId, String branchName,
            UUID fyId, UUID partyId, String customerName, InvoiceLink invoice, String reasonCode,
            String reasonLabel, String notes, String status, String taxableTotal, String cgstTotal,
            String sgstTotal, String igstTotal, String cessTotal, String roundOff, String net, Instant postedAt,
            Instant cancelledAt, String cancelReason, Instant createdAt, long version, List<ReturnLine> lines, ExchangeCredit exchange,
            @Schema(description = "Taken back without the bill: no GST is reversed") boolean noBill) {
    }

    @Schema(name = "SalesReturnExchangeCredit", description = "Only on a posted return settled by EXCHANGE. code pays the next bill (tender VOUCHER) and is shown only with returns.sales.manage.")
    public record ExchangeCredit(String code, String last4, String value, String balance, LocalDate expiresOn) {
    }

    @Schema(name = "SalesReturnReasonOption")
    public record ReasonOption(String code, String label) {
    }

    @Schema(name = "SalesReturnSettleOption")
    public record SettleOption(String code, String label) {
    }

    /**
     * What the screens need, never hard-coded in them: the reasons, statuses, restock marks and settle modes, and the
     * limits of a new return.
     */
    @Schema(name = "SalesReturnOptions")
    public record ReturnOptions(List<ReasonOption> reasons, List<String> statuses, List<String> restockStates,
            int maxLines, int invoiceSearchLimit, int notesMaxLength, int cancelReasonMaxLength, List<SettleOption> settleModes,
            @Schema(description = "The shop takes medicines back without the bill (setting returns.no_bill_allowed)") boolean noBillAllowed,
            @Schema(description = "Then only what was sold in these days") int noBillDays,
            @Schema(description = "The branches the person works at") List<BranchOption> branches) {
    }

    @Schema(name = "SalesReturnBranchOption")
    public record BranchOption(UUID id, String name) {
    }

    /** The list filters as the API receives them (all optional). */
    public record Filters(String q, String status, UUID partyId, UUID branchId, String reason, LocalDate from,
            LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public ReturnPage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = SalesReturnRules.normaliseSearch(f.q());
        if (SalesReturnRules.searchTooShort(search)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_SALES_SEARCH_TOO_SHORT",
                    "Type at least " + SalesReturnRules.MIN_SEARCH + " letters to search.").setProperty("field", "q");
        }
        String status = null;
        String wantedStatus = SalesReturnRules.blankToNull(f.status());
        if (wantedStatus != null) {
            status = SalesReturnStatus.parse(wantedStatus).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                    "RETURNS_SALES_STATUS_INVALID", "Choose a status from the list.").setProperty("field", "status"))
                    .name();
        }
        if (!SalesReturnRules.rangeValid(f.from(), f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_SALES_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.").setProperty("field", "from");
        }
        String reason = SalesReturnRules.blankToNull(f.reason());
        if (reason != null) {
            String code = reason;
            if (store.reasons().stream().noneMatch(r -> r.code().equals(code))) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_SALES_REASON_INVALID",
                        "Choose a reason from the list.").setProperty("field", "reason");
            }
        }
        if (f.branchId() != null && !store.branchExists(tenantId, f.branchId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_SALES_BRANCH_NOT_FOUND",
                    "This branch doesn't exist.");
        }
        if (f.partyId() != null && !store.customerExists(tenantId, f.partyId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_SALES_CUSTOMER_NOT_FOUND",
                    "This customer doesn't exist.");
        }
        SalesReturnStore.Filter filter = new SalesReturnStore.Filter(status, f.partyId(), f.branchId(), reason,
                search == null ? null : SalesReturnRules.likePattern(search), f.from(), f.to());
        SalesReturnStore.Summary sum = store.summary(tenantId, filter);
        long total = sum.returnCount();
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<ReturnSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(SalesReturnService::summary).toList();
        return new ReturnPage(rows, page, size, total, (int) ((total + size - 1) / size),
                new Totals(total, money(sum.netTotal()), sum.draftCount()), actions());
    }

    @Transactional(readOnly = true)
    public ReturnDetail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return read(tenantId, id);
    }

    /** The return without a permission check, for the draft service that has checked its own. */
    ReturnDetail read(UUID tenantId, UUID id) {
        Header h = store.find(tenantId, id).orElseThrow(SalesReturnService::notFound);
        ExchangeCredit exchange = !"POSTED".equals(h.status()) ? null
                : posted.exchangeNote(tenantId, id).flatMap(note -> credits.ofCreditNote(tenantId, note))
                        .map(c -> new ExchangeCredit(permissions.has(MANAGE) ? c.code() : null, c.last4(),
                                money(c.value()), money(c.balance()), c.expiresOn())).orElse(null);
        return detail(h, store.lines(tenantId, id), exchange);
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_SALES_RETURN_NOT_FOUND", "This return isn't there.");
    }

    @Transactional(readOnly = true)
    public ReturnOptions options() {
        permissions.require(VIEW);
        return new ReturnOptions(store.reasons().stream().map(r -> new ReasonOption(r.code(), r.label())).toList(),
                Arrays.stream(SalesReturnStatus.values()).map(Enum::name).toList(),
                Arrays.stream(SalesReturnRules.RestockState.values()).map(Enum::name).toList(),
                properties.maxLines(), properties.invoiceSearchLimit(), SalesReturnRules.NOTES_MAX,
                SalesReturnRules.CANCEL_REASON_MAX,
                settlements.settleOptions().stream().map(c -> new SettleOption(c.code(), c.label())).toList(),
                settings.flag(NoBillReturnService.ALLOWED), settings.number(NoBillReturnService.DAYS),
                branches.usable(TenantContext.requireTenantId()).stream().map(b -> new BranchOption(b.id(), b.name())).toList());
    }

    // ------------------------------------------------------------------ mapping

    private List<Action> actions() {
        boolean canCreate = permissions.has(MANAGE);
        boolean canBill = permissions.has("sales.bill.create");
        return Arrays.stream(ActionKey.values()).map(k -> {
            boolean can = canCreate && (k == ActionKey.NEW_RETURN || canBill);
            return new Action(k, can, can ? null : k.reason);
        }).toList();
    }

    private static ReturnSummary summary(Header h) {
        return new ReturnSummary(h.id(), h.returnNo(), h.returnDate(), h.branchId(), h.branchName(),
                h.customerName(), h.partyId(), h.salesInvoiceId(), h.salesInvoiceNo(), h.status(), h.reasonCode(),
                h.reasonLabel(), h.lineCount(), money(h.grandTotal()), h.postedAt(), h.noBill());
    }

    private static ReturnDetail detail(Header h, List<SalesReturnStore.Line> lines, ExchangeCredit exchange) {
        InvoiceLink invoice = h.salesInvoiceId() == null ? null
                : new InvoiceLink(h.salesInvoiceId(), h.salesInvoiceNo(), h.salesInvoiceDate());
        return new ReturnDetail(h.id(), h.returnNo(), h.returnDate(), h.branchId(), h.branchName(), h.fyId(),
                h.partyId(), h.customerName(), invoice, h.reasonCode(), h.reasonLabel(), h.notes(), h.status(),
                money(h.taxableTotal()), money(h.cgstTotal()), money(h.sgstTotal()), money(h.igstTotal()),
                money(h.cessTotal()), money(h.roundOff()), money(h.grandTotal()), h.postedAt(), h.cancelledAt(),
                h.cancelReason(), h.createdAt(), h.version(),
                lines.stream().map(l -> new ReturnLine(l.lineNo(), l.salesLineId(), l.itemId(), l.itemName(),
                        l.batchId(), l.batchNo(), money(l.qty()), money(l.rate()), money(l.gstRate()),
                        money(l.taxable()), money(l.cgst()), money(l.sgst()), money(l.igst()), money(l.lineTotal()),
                        l.restockState(), l.inspectionResult())).toList(), exchange, h.noBill());
    }

    private static String money(BigDecimal v) {
        return v.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}

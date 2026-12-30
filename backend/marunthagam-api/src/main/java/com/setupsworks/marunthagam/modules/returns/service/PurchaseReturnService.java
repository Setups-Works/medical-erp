package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnStatus;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnStore;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnStore.Header;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnStore.Reason;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Purchase returns to suppliers (RET-03): the HISTORY ("Supplier returns", /purchase/returns?supplier=[id]). Reading
 * needs {@code returns.purchase.view}. Tenant from the token only; the list shows the returns of every branch of the
 * tenant (with the branch), newest first. Nothing is written here: posting a return (stock OUT, debit note, supplier
 * ledger) is the Purchase return page, so until that exists the list is empty outside tests.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; also in the module AGENTS.md): the statuses are DRAFT, POSTED,
 * CANCELLED; the reasons are the platform list {@code purchase_return_reason} (expired, breakage, short-dated, wrong
 * item, rate difference); a search of 2+ letters matches the return number or the supplier name; the date range
 * filters the return date, inclusive.
 */
@Service
public class PurchaseReturnService {

    public static final String VIEW = "returns.purchase.view";
    static final int MIN_SEARCH = 2;
    private static final int MONEY_SCALE = 4;
    private static final int QTY_SCALE = 3;

    private final PurchaseReturnStore store;
    private final PermissionChecker permissions;

    private final ReturnBranches branches;
    private final PurchaseReturnProperties properties;

    PurchaseReturnService(PurchaseReturnStore store, PermissionChecker permissions, ReturnBranches branches,
            PurchaseReturnProperties properties) {
        this.store = store;
        this.permissions = permissions;
        this.branches = branches;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ what the screens receive (money as text)

    public record ReturnSummary(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
            UUID supplierId, String supplierName, String invoiceDocNo, String reason, String reasonLabel,
            String status, int lineCount, String grandTotal, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record ReturnPage(List<ReturnSummary> items, int page, int size, long totalItems, int totalPages) {
    }

    public record ReturnSupplier(UUID id, String code, String name) {
    }

    public record ReturnInvoice(UUID id, String docNo, String supplierInvoiceNo) {
    }

    public record ReturnLine(int lineNo, UUID itemId, String itemCode, String itemName, UUID batchId, String batchNo,
            LocalDate expiryDate, String qty, String rate, String taxable, String gstRate, String cgst, String sgst,
            String igst, String lineTotal) {
    }

    public record ReturnDetail(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            ReturnSupplier supplier, ReturnInvoice invoice, String reason, String reasonLabel, String notes,
            String status, String taxableTotal, String cgstTotal, String sgstTotal, String igstTotal,
            String cessTotal, String roundOff, String grandTotal, Instant postedAt, Instant cancelledAt,
            String cancelReason, Instant createdAt, long version, List<ReturnLine> lines,
            @io.swagger.v3.oas.annotations.media.Schema(description = "The goods come from damaged stock, not from the shelf") boolean fromDamaged) {
    }

    public record ReasonOption(String code, String label) {
    }

    public record ReturnBranch(UUID id, String name, String code, boolean headOffice) {
    }

    /** What the screens need: the filters, and for a new return the person's branches and the limits. */
    public record ReturnOptions(List<ReasonOption> reasons, List<String> statuses, List<ReturnBranch> branches,
            int maxLines, int notesMaxLength, int cancelReasonMaxLength) {
    }

    /** The list filters as the API receives them (all optional). */
    public record Filters(String status, UUID supplierId, UUID branchId, String reason, String q, LocalDate from,
            LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public ReturnPage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? null : f.q().trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        String status = null;
        if (f.status() != null && !f.status().isBlank()) {
            status = PurchaseReturnStatus.parse(f.status()).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                    "RETURNS_STATUS_INVALID", "Choose a status from the list.")).name();
        }
        String reason = null;
        if (f.reason() != null && !f.reason().isBlank()) {
            reason = f.reason().trim();
            String code = reason;
            if (store.reasons().stream().noneMatch(r -> r.code().equals(code))) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_REASON_INVALID",
                        "Choose a reason from the list.");
            }
        }
        PurchaseReturnStore.Filter filter = new PurchaseReturnStore.Filter(status, f.supplierId(), f.branchId(),
                reason, search == null ? null : PurchaseReturnStore.likePattern(search), f.from(), f.to());
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<ReturnSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(PurchaseReturnService::summary).toList();
        return new ReturnPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public ReturnDetail get(UUID id) {
        permissions.require(VIEW);
        return read(TenantContext.requireTenantId(), id);
    }

    /** The detail without a permission check, for the write service which has made its own. */
    ReturnDetail read(UUID tenantId, UUID id) {
        Header h = store.find(tenantId, id).orElseThrow(PurchaseReturnService::notFound);
        return detail(h, store.lines(tenantId, id));
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_PURCHASE_RETURN_NOT_FOUND", "This return isn't there.");
    }

    @Transactional(readOnly = true)
    public ReturnOptions options() {
        permissions.require(VIEW);
        return new ReturnOptions(store.reasons().stream().map(r -> new ReasonOption(r.code(), r.label())).toList(),
                Arrays.stream(PurchaseReturnStatus.values()).map(Enum::name).toList(),
                branches.usable(TenantContext.requireTenantId()).stream()
                        .map(b -> new ReturnBranch(b.id(), b.name(), b.code(), b.headOffice())).toList(),
                properties.maxLines(), PurchaseReturnRules.NOTES_MAX, PurchaseReturnRules.CANCEL_REASON_MAX);
    }

    // ------------------------------------------------------------------ mapping

    private static ReturnSummary summary(Header h) {
        return new ReturnSummary(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.supplierId(),
                h.supplierName(), h.invoiceDocNo(), h.reason(), h.reasonLabel(), h.status(), h.lineCount(),
                money(h.grandTotal()), h.version());
    }

    private static ReturnDetail detail(Header h, List<PurchaseReturnStore.Line> lines) {
        ReturnInvoice invoice = h.invoiceId() == null ? null
                : new ReturnInvoice(h.invoiceId(), h.invoiceDocNo(), h.supplierInvoiceNo());
        return new ReturnDetail(h.id(), h.branchId(), h.branchName(), h.fyId(), h.docNo(), h.docDate(),
                new ReturnSupplier(h.supplierId(), h.supplierCode(), h.supplierName()), invoice, h.reason(),
                h.reasonLabel(), h.notes(), h.status(), money(h.taxableTotal()), money(h.cgstTotal()),
                money(h.sgstTotal()), money(h.igstTotal()), money(h.cessTotal()), money(h.roundOff()),
                money(h.grandTotal()), h.postedAt(), h.cancelledAt(), h.cancelReason(), h.createdAt(), h.version(),
                lines.stream().map(l -> new ReturnLine(l.lineNo(), l.itemId(), l.itemCode(), l.itemName(),
                        l.batchId(), l.batchNo(), l.expiryDate(), qty(l.qty()), money(l.rate()), money(l.taxable()),
                        money(l.gstRate()), money(l.cgst()), money(l.sgst()), money(l.igst()), money(l.lineTotal())))
                        .toList(), h.fromDamaged());
    }

    private static String money(BigDecimal v) {
        return v.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static String qty(BigDecimal v) {
        return v.setScale(QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}

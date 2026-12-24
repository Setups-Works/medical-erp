package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore.InvoiceRef;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The picker of "Create sales return": posted sales invoices a return can be made against, and one invoice's lines
 * with how much of each can still come back. Read only; needs returns.sales.manage.
 *
 * <p>Rules set here, Prakalya to confirm: only POSTED invoices of the branches the person works at are offered; the
 * returnable quantity of a line is its sold quantity (free quantity excluded) minus what DRAFT and POSTED returns
 * already take back (CANCELLED ones give it back); a search of 2+ letters matches the invoice number or the customer
 * name; no return window is enforced (RET-09 and the window rule are unconfirmed).
 */
@Service
public class SalesReturnInvoiceService {

    private final SalesReturnStore store;
    private final ReturnBranches branches;
    private final PermissionChecker permissions;
    private final SalesReturnProperties properties;

    SalesReturnInvoiceService(SalesReturnStore store, ReturnBranches branches, PermissionChecker permissions,
            SalesReturnProperties properties) {
        this.store = store;
        this.branches = branches;
        this.permissions = permissions;
        this.properties = properties;
    }

    @Schema(name = "ReturnableInvoice")
    public record ReturnableInvoice(UUID id, String docNo, LocalDate docDate, UUID partyId, String customerName,
            UUID branchId, String branchName, String grandTotal) {
    }

    @Schema(name = "ReturnableInvoicePage")
    public record ReturnableInvoices(List<ReturnableInvoice> items, int limit) {
    }

    @Schema(name = "ReturnableInvoiceLine")
    public record ReturnableLine(UUID salesLineId, int lineNo, UUID itemId, String itemName, UUID batchId,
            String batchNo, LocalDate expiryDate, String soldQty, String returnedQty, String returnableQty,
            String rate, String gstRate) {
    }

    @Schema(name = "ReturnableInvoiceDetail")
    public record ReturnableInvoiceDetail(ReturnableInvoice invoice, List<ReturnableLine> lines) {
    }

    @Transactional(readOnly = true)
    public ReturnableInvoices search(String q, UUID branchId) {
        permissions.require(SalesReturnDraftService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String search = SalesReturnRules.normaliseSearch(q);
        if (SalesReturnRules.searchTooShort(search)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_SALES_SEARCH_TOO_SHORT",
                    "Type at least " + SalesReturnRules.MIN_SEARCH + " letters to search.").setProperty("field", "q");
        }
        Set<UUID> usable = usableBranchIds(tenantId);
        if (branchId != null && !usable.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_SALES_BRANCH_NOT_FOUND",
                    "This branch doesn't exist.");
        }
        Set<UUID> wanted = branchId == null ? usable : Set.of(branchId);
        int limit = properties.invoiceSearchLimit();
        List<ReturnableInvoice> items = wanted.isEmpty() ? List.of()
                : store.searchInvoices(tenantId, wanted, search == null ? null : SalesReturnRules.likePattern(search),
                        limit).stream().map(SalesReturnInvoiceService::invoice).toList();
        return new ReturnableInvoices(items, limit);
    }

    @Transactional(readOnly = true)
    public ReturnableInvoiceDetail get(UUID invoiceId) {
        permissions.require(SalesReturnDraftService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> usable = usableBranchIds(tenantId);
        InvoiceRef invoice = usable.isEmpty() ? null : store.invoice(tenantId, invoiceId, usable).orElse(null);
        if (invoice == null) {
            throw invoiceNotFound();
        }
        return new ReturnableInvoiceDetail(invoice(invoice), store.invoiceLines(tenantId, invoiceId).stream()
                .map(SalesReturnInvoiceService::line).toList());
    }

    static MarunthagamException invoiceNotFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_SALES_INVOICE_NOT_FOUND",
                "This invoice isn't there, or it isn't posted.");
    }

    private Set<UUID> usableBranchIds(UUID tenantId) {
        return branches.usable(tenantId).stream().map(BranchSummary::id).collect(java.util.stream.Collectors.toSet());
    }

    private static ReturnableInvoice invoice(InvoiceRef i) {
        return new ReturnableInvoice(i.id(), i.docNo(), i.docDate(), i.partyId(), i.customerName(), i.branchId(),
                i.branchName(), money(i.grandTotal()));
    }

    private static ReturnableLine line(SalesReturnStore.InvoiceLine l) {
        return new ReturnableLine(l.id(), l.lineNo(), l.itemId(), l.itemName(), l.batchId(), l.batchNo(),
                l.expiryDate(), money(l.qty()), money(l.returnedQty()),
                money(SalesReturnRules.returnable(l.qty(), l.returnedQty())), money(l.rate()), money(l.gstRate()));
    }

    private static String money(BigDecimal v) {
        return v.setScale(SalesReturnRules.SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}

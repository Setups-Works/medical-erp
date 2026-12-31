package com.setupsworks.marunthagam.modules.returns.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.SoldBill;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnableInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnableInvoicePageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnableInvoiceResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.SalesReturnMapper;
import com.setupsworks.marunthagam.modules.returns.repository.SoldBillRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SoldLineRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The picker of "Create sales return": posted sales invoices a return can be made against, and one invoice's lines
 * with how much of each can still come back. Read only; the controller asks for returns.sales.manage.
 *
 * <p>Rules set here, Prakalya to confirm: only POSTED invoices of the branches the person works at are offered; the
 * returnable quantity of a line is its sold quantity (free quantity excluded) minus what DRAFT and POSTED returns
 * already take back (CANCELLED ones give it back); a search of 2+ letters matches the invoice number or the customer
 * name; no return window is enforced (RET-09 and the window rule are unconfirmed).
 */
@Service
public class SalesReturnInvoiceService {

    private final SoldBillRepository bills;
    private final SoldLineRepository sold;
    private final SalesReturnMapper mapper;
    private final ReturnBranches branches;
    private final SalesReturnProperties properties;

    SalesReturnInvoiceService(SoldBillRepository bills, SoldLineRepository sold, SalesReturnMapper mapper,
            ReturnBranches branches, SalesReturnProperties properties) {
        this.bills = bills;
        this.sold = sold;
        this.mapper = mapper;
        this.branches = branches;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public ReturnableInvoicePageResponse search(String q, UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = SalesReturnRules.normaliseSearch(q);
        if (SalesReturnRules.searchTooShort(search)) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_SALES_SEARCH_TOO_SHORT",
                    "Type at least " + SalesReturnRules.MIN_SEARCH + " letters to search.").setProperty("field", "q");
        }
        Map<UUID, String> usable = usable(tenantId);
        if (branchId != null && !usable.containsKey(branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_SALES_BRANCH_NOT_FOUND",
                    "This branch doesn't exist.");
        }
        Set<UUID> wanted = branchId == null ? usable.keySet() : Set.of(branchId);
        int limit = properties.invoiceSearchLimit();
        List<ReturnableInvoiceResponse> items = wanted.isEmpty() ? List.of()
                : bills.findLatest(tenantId, wanted, search == null ? "%" : SearchText.contains(search), Limit.of(limit))
                        .stream().map(b -> mapper.toReturnable(b, usable.get(b.getBranchId()))).toList();
        return new ReturnableInvoicePageResponse(items, limit);
    }

    @Transactional(readOnly = true)
    public ReturnableInvoiceDetailResponse get(UUID invoiceId) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> usable = usable(tenantId);
        SoldBill bill = usable.isEmpty() ? null : bills.findPosted(tenantId, usable.keySet(), invoiceId).orElse(null);
        if (bill == null) {
            throw invoiceNotFound();
        }
        return new ReturnableInvoiceDetailResponse(mapper.toReturnable(bill, usable.get(bill.getBranchId())),
                sold.returnable(tenantId, invoiceId).stream().map(mapper::toReturnableLine).toList());
    }

    static MarunthagamException invoiceNotFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_SALES_INVOICE_NOT_FOUND",
                "This invoice isn't there, or it isn't posted.");
    }

    /** The branches the person works at, with their names. */
    private Map<UUID, String> usable(UUID tenantId) {
        return branches.usable(tenantId).stream().collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
    }
}

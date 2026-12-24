package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.returns.domain.DebitNoteStatus;
import com.setupsworks.marunthagam.modules.returns.repository.DebitNoteStore;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Debit notes raised on suppliers (RET-03, /purchase/debit-notes): the list and one note. Reading needs
 * {@code returns.debitnote.view}. Tenant from the token only. Nothing is written here: raising a debit note needs a
 * posted purchase return, the signed-off GST rules (R-08) and the supplier ledger, none of which exist yet.
 */
@Service
public class DebitNoteService {

    public static final String VIEW = "returns.debitnote.view";
    static final int MIN_SEARCH = 2;
    private static final int MONEY_SCALE = 4;

    private final DebitNoteStore store;
    private final PermissionChecker permissions;

    DebitNoteService(DebitNoteStore store, PermissionChecker permissions) {
        this.store = store;
        this.permissions = permissions;
    }

    public record DebitNoteSummary(UUID id, String branchName, String docNo, LocalDate docDate, UUID supplierId,
            String supplierName, String returnDocNo, String status, String grandTotal) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record DebitNotePage(List<DebitNoteSummary> items, int page, int size, long totalItems, int totalPages) {
    }

    public record DebitNoteSupplier(UUID id, String code, String name) {
    }

    public record DebitNoteReturn(UUID id, String docNo, String reasonLabel) {
    }

    public record DebitNoteDetail(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
            DebitNoteSupplier supplier, DebitNoteReturn purchaseReturn, String notes, String status,
            String taxableTotal, String cgstTotal, String sgstTotal, String igstTotal, String cessTotal,
            String roundOff, String grandTotal, Instant postedAt, Instant cancelledAt, String cancelReason,
            Instant createdAt, long version) {
    }

    public record DebitNoteOptions(List<String> statuses) {
    }

    /** The list filters as the API receives them (all optional). */
    public record Filters(String status, UUID supplierId, String q, LocalDate from, LocalDate to) {
    }

    @Transactional(readOnly = true)
    public DebitNotePage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? "" : f.q().trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < MIN_SEARCH) {
            throw invalid("RETURNS_SEARCH_TOO_SHORT", "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw invalid("RETURNS_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
        }
        String status = f.status() == null || f.status().isBlank() ? null
                : DebitNoteStatus.parse(f.status())
                        .orElseThrow(() -> invalid("RETURNS_STATUS_INVALID", "Choose a status from the list."))
                        .name();
        DebitNoteStore.Filter filter = new DebitNoteStore.Filter(status, f.supplierId(),
                search.isEmpty() ? null : PurchaseReturnStore.likePattern(search), f.from(), f.to());
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<DebitNoteSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(DebitNoteService::summary).toList();
        return new DebitNotePage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public DebitNoteDetail get(UUID id) {
        permissions.require(VIEW);
        return store.find(TenantContext.requireTenantId(), id).map(DebitNoteService::detail)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_DEBIT_NOTE_NOT_FOUND",
                        "This debit note isn't there."));
    }

    @Transactional(readOnly = true)
    public DebitNoteOptions options() {
        permissions.require(VIEW);
        return new DebitNoteOptions(Arrays.stream(DebitNoteStatus.values()).map(Enum::name).toList());
    }

    private static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static DebitNoteSummary summary(DebitNoteStore.Row r) {
        return new DebitNoteSummary(r.id(), r.branchName(), r.docNo(), r.docDate(), r.supplierId(), r.supplierName(),
                r.returnDocNo(), r.status(), money(r.grandTotal()));
    }

    private static DebitNoteDetail detail(DebitNoteStore.Row r) {
        DebitNoteReturn goods = r.returnId() == null ? null
                : new DebitNoteReturn(r.returnId(), r.returnDocNo(), r.returnReasonLabel());
        return new DebitNoteDetail(r.id(), r.branchId(), r.branchName(), r.docNo(), r.docDate(),
                new DebitNoteSupplier(r.supplierId(), r.supplierCode(), r.supplierName()), goods, r.notes(), r.status(),
                money(r.taxableTotal()), money(r.cgstTotal()), money(r.sgstTotal()), money(r.igstTotal()),
                money(r.cessTotal()), money(r.roundOff()), money(r.grandTotal()), r.postedAt(), r.cancelledAt(),
                r.cancelReason(), r.createdAt(), r.version());
    }

    private static String money(BigDecimal v) {
        return v.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}

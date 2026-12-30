package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNoteRules;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNoteStatus;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteStore;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteStore.Header;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Credit notes given to customers (RET-02, /sales/credit-notes "Customer adjustments"): the list and one note, read
 * side only. A note is raised and settled by posting a sales return ({@link ReturnPostingService}) or as a
 * rate-difference note; {@link CreditNotePrintService} prints it. Reading needs {@code returns.creditnote.view}. Tenant from the token only.
 *
 * <p>Rules this task set itself (Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>All statuses are listed, drafts included; the status filter narrows to one.</li>
 * <li>The summary covers the whole filtered set, not just the page: {@code noteCount}, {@code netTotal} (POSTED notes
 * only) and {@code draftCount}.</li>
 * <li>Notes of every branch of the tenant are listed, with the branch (no user-branch scoping of reads yet).</li>
 * <li>The search matches the note number, the customer's name and the sales return number.</li>
 * <li>A branch or customer that is not the tenant's is a 404, not an empty list.</li>
 * <li>The statutory time limit for issuing a GST credit note (R-08) is unconfirmed, so it is not enforced.</li>
 * </ul>
 */
@Service
public class SalesCreditNoteService {

    public static final String VIEW = "returns.creditnote.view";
    /** Money is shown at the stored scale: numeric(18,4). */
    static final int MONEY_SCALE = 4;

    /** What a person may look for on this page. Raising and settling are done on the sales return; printing is done here. */
    public enum ActionKey {
        NEW_CREDIT_NOTE("A credit note is raised by posting a sales return."),
        REFUND("The settlement is chosen when the sales return is posted."),
        ADJUST_OUTSTANDING("The settlement is chosen when the sales return is posted."),
        CARRY_FORWARD("The settlement is chosen when the sales return is posted."),
        PRINT("Open a posted credit note and choose Print.");

        private final String reason;

        ActionKey(String reason) {
            this.reason = reason;
        }
    }

    private final SalesCreditNoteStore store;
    private final PermissionChecker permissions;

    SalesCreditNoteService(SalesCreditNoteStore store, PermissionChecker permissions) {
        this.store = store;
        this.permissions = permissions;
    }

    // ------------------------------------------------------------------ what the screens receive (money as text)

    @Schema(name = "SalesCreditNoteSummary")
    public record NoteSummary(UUID id, String creditNoteNo, LocalDate noteDate, UUID branchId, String branchName,
            String customerName, UUID partyId, UUID salesReturnId, String salesReturnNo, UUID salesInvoiceId,
            String salesInvoiceNo, String status, String settleMode, String settleLabel, String net,
            Instant postedAt) {
    }

    @Schema(name = "SalesCreditNoteTotals")
    public record Totals(long noteCount, String netTotal, long draftCount) {
    }

    @Schema(name = "SalesCreditNoteAction")
    public record Action(ActionKey key, boolean available, String reason) {
    }

    /** API_GUIDELINES.md page envelope plus the summary of the whole filtered set and what can be done where. */
    @Schema(name = "SalesCreditNotePage")
    public record NotePage(List<NoteSummary> items, int page, int size, long totalItems, int totalPages,
            Totals summary, List<Action> actions) {
    }

    @Schema(name = "SalesCreditNoteReturnLink")
    public record ReturnLink(UUID id, String returnNo, LocalDate returnDate) {
    }

    @Schema(name = "SalesCreditNoteInvoiceLink")
    public record InvoiceLink(UUID id, String docNo, LocalDate docDate) {
    }

    @Schema(name = "SalesCreditNoteDetail")
    public record NoteDetail(UUID id, String creditNoteNo, LocalDate noteDate, UUID branchId, String branchName,
            UUID fyId, UUID partyId, String customerName, String customerGstin, ReturnLink salesReturn,
            InvoiceLink invoice, String settleMode, String settleLabel, String notes, String status,
            String taxableTotal, String cgstTotal, String sgstTotal, String igstTotal, String cessTotal,
            String roundOff, String net, Instant postedAt, Instant cancelledAt, String cancelReason,
            Instant createdAt, long version) {
    }

    @Schema(name = "SalesCreditNoteSettleOption")
    public record SettleOption(String code, String label) {
    }

    /** What the filters need: the settlements and the statuses, never hard-coded in the screen. */
    @Schema(name = "SalesCreditNoteOptions")
    public record NoteOptions(List<String> statuses, List<SettleOption> settleModes) {
    }

    /** The list filters as the API receives them (all optional). */
    public record Filters(String q, String status, UUID partyId, UUID branchId, String settleMode, LocalDate from,
            LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public NotePage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = SalesCreditNoteRules.normaliseSearch(f.q());
        if (SalesCreditNoteRules.searchTooShort(search)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CREDIT_NOTE_SEARCH_TOO_SHORT",
                    "Type at least " + SalesCreditNoteRules.MIN_SEARCH + " letters to search.")
                    .setProperty("field", "q");
        }
        String status = null;
        String wantedStatus = SalesCreditNoteRules.blankToNull(f.status());
        if (wantedStatus != null) {
            status = SalesCreditNoteStatus.parse(wantedStatus).orElseThrow(() -> new MarunthagamException(
                    HttpStatus.BAD_REQUEST, "RETURNS_CREDIT_NOTE_STATUS_INVALID", "Choose a status from the list.")
                    .setProperty("field", "status")).name();
        }
        if (!SalesCreditNoteRules.rangeValid(f.from(), f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.").setProperty("field", "from");
        }
        String settle = SalesCreditNoteRules.blankToNull(f.settleMode());
        if (settle != null) {
            String code = settle;
            if (store.settleOptions().stream().noneMatch(o -> o.code().equals(code))) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CREDIT_NOTE_SETTLE_MODE_INVALID",
                        "Choose a settlement from the list.").setProperty("field", "settleMode");
            }
        }
        if (f.branchId() != null && !store.branchExists(tenantId, f.branchId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_CREDIT_NOTE_BRANCH_NOT_FOUND",
                    "This branch doesn't exist.");
        }
        if (f.partyId() != null && !store.customerExists(tenantId, f.partyId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_CREDIT_NOTE_CUSTOMER_NOT_FOUND",
                    "This customer doesn't exist.");
        }
        SalesCreditNoteStore.Filter filter = new SalesCreditNoteStore.Filter(status, f.partyId(), f.branchId(),
                settle, search == null ? null : SalesCreditNoteRules.likePattern(search), f.from(), f.to());
        SalesCreditNoteStore.Summary sum = store.summary(tenantId, filter);
        long total = sum.noteCount();
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<NoteSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(SalesCreditNoteService::summary)
                        .toList();
        return new NotePage(rows, page, size, total, (int) ((total + size - 1) / size),
                new Totals(total, money(sum.netTotal()), sum.draftCount()), actions());
    }

    @Transactional(readOnly = true)
    public NoteDetail get(UUID id) {
        permissions.require(VIEW);
        return load(id);
    }

    /** One note of the caller's tenant; the caller checks its own permission. */
    NoteDetail load(UUID id) {
        return detail(store.find(TenantContext.requireTenantId(), id).orElseThrow(SalesCreditNoteService::notFound));
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_CREDIT_NOTE_NOT_FOUND",
                "This credit note isn't there.");
    }

    @Transactional(readOnly = true)
    public NoteOptions options() {
        permissions.require(VIEW);
        return new NoteOptions(Arrays.stream(SalesCreditNoteStatus.values()).map(Enum::name).toList(),
                store.settleOptions().stream().map(o -> new SettleOption(o.code(), o.label())).toList());
    }

    // ------------------------------------------------------------------ mapping

    private List<Action> actions() {
        boolean canPrint = permissions.has(CreditNotePrintService.PRINT);
        return Arrays.stream(ActionKey.values())
                .map(k -> new Action(k, k == ActionKey.PRINT && canPrint, k.reason)).toList();
    }

    private static NoteSummary summary(Header h) {
        return new NoteSummary(h.id(), h.creditNoteNo(), h.noteDate(), h.branchId(), h.branchName(),
                h.customerName(), h.partyId(), h.salesReturnId(), h.salesReturnNo(), h.salesInvoiceId(),
                h.salesInvoiceNo(), h.status(), h.settleMode(), h.settleLabel(), money(h.grandTotal()),
                h.postedAt());
    }

    private static NoteDetail detail(Header h) {
        ReturnLink ret = h.salesReturnId() == null ? null
                : new ReturnLink(h.salesReturnId(), h.salesReturnNo(), h.salesReturnDate());
        InvoiceLink invoice = h.salesInvoiceId() == null ? null
                : new InvoiceLink(h.salesInvoiceId(), h.salesInvoiceNo(), h.salesInvoiceDate());
        return new NoteDetail(h.id(), h.creditNoteNo(), h.noteDate(), h.branchId(), h.branchName(), h.fyId(),
                h.partyId(), h.customerName(), h.customerGstin(), ret, invoice, h.settleMode(), h.settleLabel(),
                h.notes(), h.status(), money(h.taxableTotal()), money(h.cgstTotal()), money(h.sgstTotal()),
                money(h.igstTotal()), money(h.cessTotal()), money(h.roundOff()), money(h.grandTotal()),
                h.postedAt(), h.cancelledAt(), h.cancelReason(), h.createdAt(), h.version());
    }

    private static String money(BigDecimal v) {
        return v.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}

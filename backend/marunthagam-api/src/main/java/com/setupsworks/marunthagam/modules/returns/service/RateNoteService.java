package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents;
import com.setupsworks.marunthagam.modules.returns.repository.RateNoteStore;
import com.setupsworks.marunthagam.modules.returns.repository.RateNoteStore.Bucket;
import com.setupsworks.marunthagam.modules.returns.repository.RateNoteStore.Invoice;
import com.setupsworks.marunthagam.modules.returns.repository.RateNoteStore.NewLine;
import com.setupsworks.marunthagam.modules.returns.repository.RateNoteStore.Note;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Financial (rate-difference) credit and debit notes without stock (ACC-15, /finance/notes): a credit note to a customer (side SALE) or a debit note to a supplier
 * (side PURCHASE) for a price difference on a posted invoice. Reading needs returns.ratenote.view, raising and cancelling returns.ratenote.manage; the person must
 * work at the invoice's branch. Builder's rules (confidence C, RESEARCHED_ANSWERS.md): the GST rate of each line must be one of the invoice's own rates (GST at the original
 * rate) and is split CGST + SGST or IGST the way the invoice was; per rate the note may not take more taxable value than the invoice had there, counting the live notes already
 * raised; a reason is required; the date is today (not before the invoice); no rounding; posted when made (no stock moves), cancelled with a reason by a mirror voucher, never
 * edited; the number is the branch's RCN (credit) or RDN (debit) series; a credit note's settlement comes from the credit_note_settle_mode list. The customer ledger, outstanding and
 * supplier ledger already read these tables, and the books post a voucher from the event (rules SALES_RATE_NOTE / PURCHASE_RATE_NOTE).
 */
@Service
public class RateNoteService {

    public static final String VIEW = "returns.ratenote.view";
    public static final String MANAGE = "returns.ratenote.manage";
    static final String CREDIT_TYPE = "RCN";
    static final String DEBIT_TYPE = "RDN";
    static final int PAGE_MAX = 100;
    static final int LINES_MAX = 20;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    @Schema(name = "RateNoteBucket")
    public record BucketView(String gstRate, String taxable, String noted, String room) {
    }

    @Schema(name = "RateNoteInvoice")
    public record InvoiceView(UUID id, String side, String docNo, LocalDate docDate, String partyName, String grandTotal, String split, List<BucketView> buckets) {
    }

    @Schema(name = "RateNoteSummary")
    public record NoteView(UUID id, String side, String kind, String docNo, LocalDate docDate, UUID partyId, String partyName, UUID invoiceId, String invoiceNo, String taxable, String tax, String grandTotal, String settleMode,
            String notes, String status, String cancelReason, long version) {
    }

    @Schema(name = "RateNotePage")
    public record Page(List<NoteView> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "RateNoteLineView")
    public record LineView(String gstRate, String taxable, String cgst, String sgst, String igst) {
    }

    @Schema(name = "RateNoteDetail")
    public record Detail(NoteView note, List<LineView> lines) {
    }

    @Schema(name = "RateNoteSettle")
    public record SettleView(String code, String label) {
    }

    @Schema(name = "RateNoteOptions")
    public record Options(List<SettleView> settleModes, int notesMax, int linesMax) {
    }

    @Schema(name = "RateNoteLineRequest")
    public record LineInput(String gstRate, String taxable) {
    }

    @Schema(name = "RateNoteRequest")
    public record NoteInput(String side, UUID invoiceId, List<LineInput> lines, String notes, String settleMode) {
    }

    public record Created(Detail detail, boolean replayed) {
    }

    private final RateNoteStore store;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final ApplicationEventPublisher events;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    RateNoteService(RateNoteStore store, ReturnBranches branches, BranchFiscalYear years, NumberSeriesFacade numbers, ApplicationEventPublisher events, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.events = events;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        return new Options(store.settleOptions().stream().filter(RateNoteService::noGoods).map(s -> new SettleView(s.code(), s.label())).toList(), 200, LINES_MAX);
    }

    @Transactional(readOnly = true)
    public Page list(String side, String status, String q, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String sd = side == null || side.isBlank() || side.equalsIgnoreCase("ALL") ? null : side.trim().toUpperCase(Locale.ROOT);
        if (sd != null && !sd.equals("SALE") && !sd.equals("PURCHASE")) {
            throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_SIDE_INVALID", "Side must be SALE, PURCHASE or ALL.", "side");
        }
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("POSTED") && !st.equals("CANCELLED")) {
            throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_STATUS_INVALID", "Status must be POSTED, CANCELLED or ALL.", "status");
        }
        String like = like(q, "RATE_NOTE_SEARCH_TOO_SHORT");
        if (from != null && to != null && from.isAfter(to)) {
            throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.", "from");
        }
        int sz = Math.min(Math.max(size, 1), PAGE_MAX);
        long total = store.count(tenantId, sd, st, like, from, to);
        long offset = (long) page * sz;
        List<NoteView> rows = offset >= total ? List.of() : store.notes(tenantId, sd, st, like, from, to, (int) offset, sz).stream().map(RateNoteService::view).toList();
        return new Page(rows, page, sz, total, (int) ((total + sz - 1) / sz));
    }

    @Transactional(readOnly = true)
    public Detail get(String side, UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, side(side), id);
    }

    /** Posted invoices to raise a note against: the newest matching a number or a name (2+ letters), at the branches the person works at. */
    @Transactional(readOnly = true)
    public List<InvoiceView> invoices(String side, String q) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String sd = side(side);
        return store.invoices(tenantId, sd, like(q, "RATE_NOTE_SEARCH_TOO_SHORT"), usable(tenantId), 20).stream().map(i -> invoiceView(tenantId, i)).toList();
    }

    @Transactional(readOnly = true)
    public InvoiceView invoice(String side, UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String sd = side(side);
        return invoiceView(tenantId, store.invoice(tenantId, sd, id, usable(tenantId)).orElseThrow(RateNoteService::invoiceNotFound));
    }

    @Transactional
    public Created create(NoteInput in, UUID key) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String side = side(in.side());
        if (key != null) {
            var earlier = store.byKey(tenantId, side, key);
            if (earlier.isPresent()) {
                Detail d = detail(tenantId, side, earlier.get());
                if (!in.invoiceId().equals(invoiceOf(tenantId, side, earlier.get()))) {
                    throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH", "This Idempotency-Key was used for another note.");
                }
                return new Created(d, true);
            }
        }
        if (in.invoiceId() == null) {
            throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_INVOICE_REQUIRED", "Choose the invoice.", "invoiceId");
        }
        Invoice invoice = store.invoice(tenantId, side, in.invoiceId(), usable(tenantId)).orElseThrow(RateNoteService::invoiceNotFound);
        String notes = in.notes() == null ? "" : in.notes().strip().replaceAll("\\s+", " ");
        if (notes.isEmpty() || notes.length() > 200 || CONTROL.matcher(notes).find()) {
            throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_REASON_INVALID", "Say what the difference is for, in up to 200 characters.", "notes");
        }
        String settle = null;
        if ("SALE".equals(side)) {
            String code = in.settleMode() == null ? "" : in.settleMode().trim();
            settle = store.settleOptions().stream().filter(RateNoteService::noGoods).map(RateNoteStore.Settle::code).filter(code::equals).findFirst()
                    .orElseThrow(() -> bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_SETTLE_INVALID", "Choose how the customer is settled.", "settleMode"));
        }
        if (in.lines() == null || in.lines().isEmpty() || in.lines().size() > LINES_MAX) {
            throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_LINES_REQUIRED", "Add 1 to " + LINES_MAX + " lines, one per GST rate.", "lines");
        }
        LocalDate today = LocalDate.now(clock.withZone(java.time.ZoneId.of("Asia/Kolkata")));
        if (today.isBefore(invoice.docDate())) {
            throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_DATE_INVALID", "The note can't be dated before the invoice.", "invoiceId");
        }
        List<Bucket> buckets = store.buckets(tenantId, side, invoice.id());
        List<NewLine> lines = new ArrayList<>();
        Set<BigDecimal> seen = new java.util.HashSet<>();
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        for (int i = 0; i < in.lines().size(); i++) {
            LineInput l = in.lines().get(i);
            String at = "lines[" + i + "].";
            BigDecimal rate = decimal(l.gstRate(), 4);
            BigDecimal amount = decimal(l.taxable(), 2);
            if (rate == null) {
                throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_RATE_INVALID", "Choose one of the GST rates of the invoice.", at + "gstRate");
            }
            Bucket b = buckets.stream().filter(x -> x.gstRate().compareTo(rate) == 0).findFirst().orElseThrow(
                    () -> bad(HttpStatus.UNPROCESSABLE_ENTITY, "RATE_NOTE_RATE_NOT_ON_INVOICE", "This invoice has no line at " + rate.stripTrailingZeros().toPlainString() + "% GST. The note uses the invoice's own rates.", at + "gstRate"));
            if (!seen.add(b.gstRate().stripTrailingZeros())) {
                throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_RATE_DUPLICATE", "Each GST rate once.", at + "gstRate");
            }
            if (amount == null || amount.signum() <= 0 || amount.compareTo(new BigDecimal("9999999999999.99")) > 0) {
                throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_AMOUNT_INVALID", "Enter the price difference above 0, up to 2 decimals.", at + "taxable");
            }
            BigDecimal room = b.taxable().subtract(b.noted());
            if (amount.compareTo(room) > 0) {
                throw bad(HttpStatus.UNPROCESSABLE_ENTITY, "RATE_NOTE_EXCEEDS_INVOICE", "At " + rate.stripTrailingZeros().toPlainString() + "% only " + room.setScale(2, RoundingMode.HALF_UP).toPlainString() + " of the invoice's value is left to adjust.", at + "taxable");
            }
            BigDecimal tax = amount.multiply(rate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal c = BigDecimal.ZERO;
            BigDecimal s = BigDecimal.ZERO;
            BigDecimal g = BigDecimal.ZERO;
            if (invoice.inter()) {
                g = tax;
            } else {
                c = tax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
                s = tax.subtract(c);
            }
            lines.add(new NewLine(rate.setScale(4, RoundingMode.UNNECESSARY), amount.setScale(2, RoundingMode.UNNECESSARY), c, s, g));
            taxable = taxable.add(amount);
            cgst = cgst.add(c);
            sgst = sgst.add(s);
            igst = igst.add(g);
        }
        BigDecimal grand = taxable.add(cgst).add(sgst).add(igst);
        UUID fyId = years.on(invoice.branchId(), today).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RATE_NOTE_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(invoice.branchId(), "SALE".equals(side) ? CREDIT_TYPE : DEBIT_TYPE, fyId, null).number();
        UUID userId = TenantContext.userId().orElse(null);
        UUID id = store.insert(new RateNoteStore.NewNote(tenantId, side, invoice.branchId(), fyId, docNo, today, invoice.partyId(), invoice.partyName(), invoice.partyGstin(), invoice.id(), settle, notes, taxable, cgst, sgst, igst, grand, key, userId,
                clock.instant()), lines);
        String kind = "SALE".equals(side) ? "credit" : "debit";
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.RATE_NOTE, id, "Raised rate-difference " + kind + " note " + docNo + " of " + grand.setScale(2, RoundingMode.HALF_UP).toPlainString() + " against " + invoice.docNo())
                .after(Map.of("side", side, "invoice", invoice.docNo(), "grandTotal", grand.setScale(2, RoundingMode.HALF_UP).toPlainString())));
        if ("SALE".equals(side)) {
            events.publishEvent(new ReturnNoteEvents.CreditNotePosted(tenantId, invoice.branchId(), id, docNo, today, invoice.partyId(), invoice.partyName(), taxable, cgst, sgst, igst, BigDecimal.ZERO, BigDecimal.ZERO, grand, settle, true));
        } else {
            events.publishEvent(new ReturnNoteEvents.DebitNotePosted(tenantId, invoice.branchId(), id, docNo, today, invoice.partyId(), taxable, cgst, sgst, igst, BigDecimal.ZERO, grand, true,
                    store.purchaseInputCredit(tenantId, invoice.id())));
        }
        return new Created(detail(tenantId, side, id), false);
    }

    @Transactional
    public Detail cancel(String sideText, UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String side = side(sideText);
        Note n = store.find(tenantId, side, id, true).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "RATE_NOTE_NOT_FOUND", "This note doesn't exist."));
        if (Versions.fromIfMatch(ifMatch) != n.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!usable(tenantId).contains(n.branchId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "RATE_NOTE_NOT_FOUND", "This note doesn't exist.");
        }
        if (!"POSTED".equals(n.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RATE_NOTE_NOT_POSTED", "Only a posted note can be cancelled. This one is " + n.status().toLowerCase(Locale.ROOT) + ".");
        }
        String reason = reasonText == null ? "" : reasonText.strip().replaceAll("\\s+", " ");
        if (reason.isEmpty() || reason.length() > 200 || CONTROL.matcher(reason).find()) {
            throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_REASON_INVALID", "Say why, in up to 200 characters.", "reason");
        }
        store.cancel(tenantId, side, id, reason, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RATE_NOTE, id, "Cancelled rate-difference note " + n.docNo()).before(Map.of("status", "POSTED")).after(Map.of("status", "CANCELLED", "reason", reason)));
        LocalDate today = LocalDate.now(clock.withZone(java.time.ZoneId.of("Asia/Kolkata")));
        events.publishEvent("SALE".equals(side) ? new ReturnNoteEvents.CreditNoteCancelled(tenantId, n.branchId(), id, n.docNo(), today, true) : new ReturnNoteEvents.DebitNoteCancelled(tenantId, n.branchId(), id, n.docNo(), today, true));
        return detail(tenantId, side, id);
    }

    // ------------------------------------------------------------------ helpers

    private Collection<UUID> usable(UUID tenantId) {
        Collection<UUID> ids = branches.usable(tenantId).stream().map(BranchSummary::id).collect(Collectors.toSet());
        return ids.isEmpty() ? List.of(new UUID(0, 0)) : ids;
    }

    private UUID invoiceOf(UUID tenantId, String side, UUID noteId) {
        return store.find(tenantId, side, noteId, false).map(Note::invoiceId).orElse(null);
    }

    private Detail detail(UUID tenantId, String side, UUID id) {
        Note n = store.find(tenantId, side, id, false).filter(x -> usable(tenantId).contains(x.branchId())).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "RATE_NOTE_NOT_FOUND", "This note doesn't exist."));
        return new Detail(view(n), store.lines(tenantId, side, id).stream().map(l -> new LineView(l.gstRate().stripTrailingZeros().toPlainString(), money(l.taxable()), money(l.cgst()), money(l.sgst()), money(l.igst()))).toList());
    }

    private InvoiceView invoiceView(UUID tenantId, Invoice i) {
        List<BucketView> buckets = store.buckets(tenantId, i.side(), i.id()).stream()
                .map(b -> new BucketView(b.gstRate().stripTrailingZeros().toPlainString(), money(b.taxable()), money(b.noted()), money(b.taxable().subtract(b.noted()).max(BigDecimal.ZERO)))).toList();
        return new InvoiceView(i.id(), i.side(), i.docNo(), i.docDate(), i.partyName(), money(i.grandTotal()), i.inter() ? "IGST" : "CGST_SGST", buckets);
    }

    private static NoteView view(Note n) {
        return new NoteView(n.id(), n.side(), "SALE".equals(n.side()) ? "CREDIT" : "DEBIT", n.docNo(), n.docDate(), n.partyId(), n.partyName(), n.invoiceId(), n.invoiceNo(), money(n.taxable()), money(n.cgst().add(n.sgst()).add(n.igst())),
                money(n.grand()), n.settleMode(), n.notes(), n.status(), n.cancelReason(), n.version());
    }

    private static String side(String s) {
        String t = s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
        if (!t.equals("SALE") && !t.equals("PURCHASE")) {
            throw bad(HttpStatus.BAD_REQUEST, "RATE_NOTE_SIDE_INVALID", "Side must be SALE or PURCHASE.", "side");
        }
        return t;
    }

    private static String like(String q, String code) {
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (search.isEmpty()) {
            return null;
        }
        if (search.length() < 2) {
            throw bad(HttpStatus.BAD_REQUEST, code, "Type at least 2 letters to search.", "q");
        }
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static BigDecimal decimal(String text, int scale) {
        try {
            BigDecimal v = new BigDecimal(text == null ? "" : text.trim());
            return v.scale() <= scale ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException invoiceNotFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "RATE_NOTE_INVOICE_NOT_FOUND", "This invoice doesn't exist, isn't posted, or is at a branch you don't work at.");
    }

    private static MarunthagamException bad(HttpStatus status, String code, String message, String field) {
        return new MarunthagamException(status, code, message).setProperty("field", field);
    }

    /** No goods come back with a rate difference, so there is nothing to exchange. */
    private static boolean noGoods(RateNoteStore.Settle s) {
        return !"EXCHANGE".equals(s.code());
    }
}

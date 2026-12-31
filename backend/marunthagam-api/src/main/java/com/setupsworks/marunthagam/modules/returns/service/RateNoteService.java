package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents;
import com.setupsworks.marunthagam.modules.returns.domain.BoughtBill;
import com.setupsworks.marunthagam.modules.returns.domain.NoteNumber;
import com.setupsworks.marunthagam.modules.returns.domain.NoteTotals;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseDebitNote;
import com.setupsworks.marunthagam.modules.returns.domain.RateNote;
import com.setupsworks.marunthagam.modules.returns.domain.RateNoteBill;
import com.setupsworks.marunthagam.modules.returns.domain.RateNoteLine;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnPlace;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNote;
import com.setupsworks.marunthagam.modules.returns.domain.SoldBill;
import com.setupsworks.marunthagam.modules.returns.dto.request.RateNoteLineRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.RateNoteRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteCreatedResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteInvoiceResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNotePageResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.AmountText;
import com.setupsworks.marunthagam.modules.returns.mapper.RateNoteMapper;
import com.setupsworks.marunthagam.modules.returns.repository.BoughtBillRepository;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseDebitNoteRepository;
import com.setupsworks.marunthagam.modules.returns.repository.RateNoteLineRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SoldBillRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Financial (rate-difference) credit and debit notes without stock (ACC-15, /finance/notes): a credit note to a customer (side SALE) or a debit note to a supplier
 * (side PURCHASE) for a price difference on a posted invoice. Reading needs returns.ratenote.view, raising and cancelling returns.ratenote.manage (checked on the controller); the person must
 * work at the invoice's branch. Builder's rules (confidence C, RESEARCHED_ANSWERS.md): the GST rate of each line must be one of the invoice's own rates (GST at the original
 * rate) and is split CGST + SGST or IGST the way the invoice was; per rate the note may not take more taxable value than the invoice had there, counting the live notes already
 * raised; a reason is required; the date is today (not before the invoice); no rounding; posted when made (no stock moves), cancelled with a reason by a mirror voucher, never
 * edited; the number is the branch's RCN (credit) or RDN (debit) series; a credit note's settlement comes from the credit_note_settle_mode list. The customer ledger, outstanding and
 * supplier ledger already read these tables, and the books post a voucher from the event (rules SALES_RATE_NOTE / PURCHASE_RATE_NOTE).
 */
@Service
public class RateNoteService {

    static final String CREDIT_TYPE = "RCN";
    static final String DEBIT_TYPE = "RDN";
    static final int LINES_MAX = 20;
    static final int NOTES_MAX = 200;
    /** The platform list of how a customer is settled. */
    static final String SETTLE_MODES = "credit_note_settle_mode";
    private static final String SALE = "SALE";
    private static final String PURCHASE = "PURCHASE";
    private static final String ALL = "ALL";
    private static final int MIN_SEARCH = 2;
    private static final int INVOICES_SHOWN = 20;
    private static final LocalDate EARLIEST = LocalDate.of(1900, 1, 1);
    private static final LocalDate LATEST = LocalDate.of(9999, 12, 31);
    private static final BigDecimal AMOUNT_MAX = new BigDecimal("9999999999999.99");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    /** What an invoice has at one GST rate and what live rate notes already took of it. */
    private record Bucket(BigDecimal gstRate, BigDecimal taxable, BigDecimal noted) {

        BigDecimal room() {
            return taxable.subtract(noted);
        }
    }

    private record Rates(List<Bucket> buckets, boolean interState) {
    }

    private final SalesCreditNoteRepository creditNotes;
    private final PurchaseDebitNoteRepository debitNotes;
    private final RateNoteLineRepository noteLines;
    private final SoldBillRepository soldBills;
    private final BoughtBillRepository boughtBills;
    private final ReturnPlaceRepository places;
    private final LookupLists lookups;
    private final RateNoteMapper mapper;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final ApplicationEventPublisher events;
    private final AuditRecorder audit;
    private final Clock clock;

    RateNoteService(SalesCreditNoteRepository creditNotes, PurchaseDebitNoteRepository debitNotes,
            RateNoteLineRepository noteLines, SoldBillRepository soldBills, BoughtBillRepository boughtBills,
            ReturnPlaceRepository places, LookupLists lookups, RateNoteMapper mapper, ReturnBranches branches,
            BranchFiscalYear years, NumberSeriesFacade numbers, ApplicationEventPublisher events, AuditRecorder audit,
            Clock clock) {
        this.creditNotes = creditNotes;
        this.debitNotes = debitNotes;
        this.noteLines = noteLines;
        this.soldBills = soldBills;
        this.boughtBills = boughtBills;
        this.places = places;
        this.lookups = lookups;
        this.mapper = mapper;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.events = events;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public RateNoteOptionsResponse options() {
        return new RateNoteOptionsResponse(settleModes().map(mapper::toSettle).toList(), NOTES_MAX, LINES_MAX);
    }

    @Transactional(readOnly = true)
    public RateNotePageResponse list(String side, String status, String q, LocalDate from, LocalDate to, int page,
            int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String wantedSide = filter(side);
        if (!List.of(ALL, SALE, PURCHASE).contains(wantedSide)) {
            throw bad(ErrorKind.INVALID, "RATE_NOTE_SIDE_INVALID", "Side must be SALE, PURCHASE or ALL.", "side");
        }
        String wantedStatus = filter(status);
        if (!List.of(ALL, "POSTED", "CANCELLED").contains(wantedStatus)) {
            throw bad(ErrorKind.INVALID, "RATE_NOTE_STATUS_INVALID", "Status must be POSTED, CANCELLED or ALL.", "status");
        }
        String contains = contains(q);
        if (from != null && to != null && from.isAfter(to)) {
            throw bad(ErrorKind.INVALID, "RATE_NOTE_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.",
                    "from");
        }
        Page<RateNoteLineRepository.NoteRow> found = noteLines.findNotes(tenantId, wantedSide, wantedStatus, contains,
                from == null ? EARLIEST : from, to == null ? LATEST : to, Paging.at(page, size));
        return new RateNotePageResponse(found.map(mapper::toSummary).getContent(), page, size, found.getTotalElements(),
                found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public RateNoteDetailResponse get(String side, UUID id) {
        return detail(TenantContext.requireTenantId(), side(side), id);
    }

    /** Posted invoices to raise a note against: the newest matching a number or a name (2+ letters), at the branches the person works at. */
    @Transactional(readOnly = true)
    public List<RateNoteInvoiceResponse> invoices(String sideText, String q) {
        UUID tenantId = TenantContext.requireTenantId();
        String side = side(sideText);
        String contains = contains(q);
        Limit limit = Limit.of(INVOICES_SHOWN);
        List<? extends RateNoteBill> found = SALE.equals(side)
                ? soldBills.findPosted(tenantId, usable(tenantId), contains, limit)
                : boughtBills.findPosted(tenantId, usable(tenantId), contains, limit);
        return found.stream().map(bill -> invoice(tenantId, side, bill)).toList();
    }

    @Transactional(readOnly = true)
    public RateNoteInvoiceResponse invoice(String sideText, UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        String side = side(sideText);
        return invoice(tenantId, side, SALE.equals(side) ? soldBill(tenantId, id) : boughtBill(tenantId, id));
    }

    // ------------------------------------------------------------------ changes

    @Transactional
    public RateNoteCreatedResponse create(RateNoteRequest in, UUID key) {
        UUID tenantId = TenantContext.requireTenantId();
        String side = side(in.side());
        boolean sale = SALE.equals(side);
        if (key != null) {
            noteLines.lock("rate-note:" + tenantId + ":" + side + ":" + key);
            RateNoteDetailResponse earlier = byKey(tenantId, side, key);
            if (earlier != null) {
                if (!earlier.note().invoiceId().equals(in.invoiceId())) {
                    throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                            "This Idempotency-Key was used for another note.");
                }
                return new RateNoteCreatedResponse(earlier, true);
            }
        }
        if (in.invoiceId() == null) {
            throw bad(ErrorKind.INVALID, "RATE_NOTE_INVOICE_REQUIRED", "Choose the invoice.", "invoiceId");
        }
        SoldBill sold = sale ? soldBill(tenantId, in.invoiceId()) : null;
        BoughtBill bought = sale ? null : boughtBill(tenantId, in.invoiceId());
        RateNoteBill bill = sale ? sold : bought;
        String notes = reason(in.notes(), "Say what the difference is for, in up to 200 characters.", "notes");
        String settle = null;
        if (sale) {
            String code = in.settleMode() == null ? "" : in.settleMode().trim();
            settle = settleModes().map(LookupLists.LookupItem::code).filter(code::equals).findFirst().orElseThrow(
                    () -> bad(ErrorKind.INVALID, "RATE_NOTE_SETTLE_INVALID", "Choose how the customer is settled.", "settleMode"));
        }
        if (in.lines() == null || in.lines().isEmpty() || in.lines().size() > LINES_MAX) {
            throw bad(ErrorKind.INVALID, "RATE_NOTE_LINES_REQUIRED", "Add 1 to " + LINES_MAX + " lines, one per GST rate.", "lines");
        }
        LocalDate today = today();
        if (today.isBefore(bill.getDocDate())) {
            throw bad(ErrorKind.INVALID, "RATE_NOTE_DATE_INVALID", "The note can't be dated before the invoice.", "invoiceId");
        }
        // Two notes for the same invoice wait for each other, so together they can't take more than it has.
        noteLines.lock("rate-note-invoice:" + bill.getId());
        List<RateNoteLine.Tax> lines = taxed(in.lines(), rates(tenantId, side, bill.getId()));
        NoteTotals totals = totals(lines);
        UUID fyId = years.on(bill.getBranchId(), today).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION,
                "RATE_NOTE_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        NoteNumber number = new NoteNumber(fyId, numbers.next(bill.getBranchId(), sale ? CREDIT_TYPE : DEBIT_TYPE, fyId,
                null).number(), today);
        ReturnPlace place = places.getReferenceById(bill.getBranchId());
        UUID userId = TenantContext.userId().orElse(null);
        // Written before the event: the books read these tables with SQL in the same transaction.
        UUID id = sale
                ? save(SalesCreditNote.ofRateDifference(tenantId, place, number, sold, settle, notes, totals, key, userId,
                        clock.instant()), lines)
                : save(PurchaseDebitNote.ofRateDifference(tenantId, place, number, bought, notes, totals, key, userId,
                        clock.instant()), lines);
        String grand = AmountText.rupees(totals.getGrand());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.RATE_NOTE, id, "Raised rate-difference "
                + (sale ? "credit" : "debit") + " note " + number.docNo() + " of " + grand + " against " + bill.getDocNo())
                .after(Map.of("side", side, "invoice", bill.getDocNo(), "grandTotal", grand)));
        events.publishEvent(sale
                ? new ReturnNoteEvents.CreditNotePosted(tenantId, bill.getBranchId(), id, number.docNo(), today,
                        sold.getParty() == null ? null : sold.getParty().getId(), sold.getPartyName(), totals.getTaxable(),
                        totals.getCgst(), totals.getSgst(), totals.getIgst(), BigDecimal.ZERO, BigDecimal.ZERO,
                        totals.getGrand(), settle, true)
                : new ReturnNoteEvents.DebitNotePosted(tenantId, bill.getBranchId(), id, number.docNo(), today,
                        bought.getParty().getId(), totals.getTaxable(), totals.getCgst(), totals.getSgst(),
                        totals.getIgst(), BigDecimal.ZERO, totals.getGrand(), true, bought.isInputCredit()));
        return new RateNoteCreatedResponse(detail(tenantId, side, id), false);
    }

    private UUID save(SalesCreditNote note, List<RateNoteLine.Tax> lines) {
        creditNotes.save(note);
        noteLines.saveAllAndFlush(IntStream.range(0, lines.size())
                .mapToObj(i -> RateNoteLine.of(note, i + 1, lines.get(i))).toList());
        return note.getId();
    }

    private UUID save(PurchaseDebitNote note, List<RateNoteLine.Tax> lines) {
        debitNotes.save(note);
        noteLines.saveAllAndFlush(IntStream.range(0, lines.size())
                .mapToObj(i -> RateNoteLine.of(note, i + 1, lines.get(i))).toList());
        return note.getId();
    }

    @Transactional
    public RateNoteDetailResponse cancel(String sideText, UUID id, String reasonText, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        String side = side(sideText);
        boolean sale = SALE.equals(side);
        RateNote note = (sale ? creditNotes.findRateNoteForUpdate(tenantId, id).map(RateNote.class::cast)
                : debitNotes.findRateNoteForUpdate(tenantId, id).map(RateNote.class::cast))
                .orElseThrow(RateNoteService::notFound);
        if (version != note.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        UUID branchId = note.getPlace().getId();
        if (!usable(tenantId).contains(branchId)) {
            throw notFound();
        }
        if (!"POSTED".equals(note.getStatus().name())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RATE_NOTE_NOT_POSTED",
                    "Only a posted note can be cancelled. This one is " + note.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        String reason = reason(reasonText, "Say why, in up to 200 characters.", "reason");
        note.cancel(reason, TenantContext.userId().orElse(null), clock.instant());
        creditNotes.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RATE_NOTE, id, "Cancelled rate-difference note " + note.getDocNo())
                .before(Map.of("status", "POSTED")).after(Map.of("status", "CANCELLED", "reason", reason)));
        events.publishEvent(sale ? new ReturnNoteEvents.CreditNoteCancelled(tenantId, branchId, id, note.getDocNo(), today(), true)
                : new ReturnNoteEvents.DebitNoteCancelled(tenantId, branchId, id, note.getDocNo(), today(), true));
        return detail(tenantId, side, id);
    }

    // ------------------------------------------------------------------ helpers

    /** Checks the lines against the invoice's own rates and splits their GST the way the invoice was. */
    private static List<RateNoteLine.Tax> taxed(List<RateNoteLineRequest> wanted, Rates invoice) {
        List<RateNoteLine.Tax> lines = new ArrayList<>();
        Set<BigDecimal> seen = new HashSet<>();
        for (int i = 0; i < wanted.size(); i++) {
            String at = "lines[" + i + "].";
            BigDecimal rate = decimal(wanted.get(i).gstRate(), 4);
            BigDecimal amount = decimal(wanted.get(i).taxable(), 2);
            if (rate == null) {
                throw bad(ErrorKind.INVALID, "RATE_NOTE_RATE_INVALID", "Choose one of the GST rates of the invoice.", at + "gstRate");
            }
            Bucket bucket = invoice.buckets().stream().filter(b -> b.gstRate().compareTo(rate) == 0).findFirst().orElseThrow(
                    () -> bad(ErrorKind.RULE_VIOLATION, "RATE_NOTE_RATE_NOT_ON_INVOICE", "This invoice has no line at "
                            + AmountText.plain(rate) + "% GST. The note uses the invoice's own rates.", at + "gstRate"));
            if (!seen.add(bucket.gstRate().stripTrailingZeros())) {
                throw bad(ErrorKind.INVALID, "RATE_NOTE_RATE_DUPLICATE", "Each GST rate once.", at + "gstRate");
            }
            if (amount == null || amount.signum() <= 0 || amount.compareTo(AMOUNT_MAX) > 0) {
                throw bad(ErrorKind.INVALID, "RATE_NOTE_AMOUNT_INVALID", "Enter the price difference above 0, up to 2 decimals.", at + "taxable");
            }
            if (amount.compareTo(bucket.room()) > 0) {
                throw bad(ErrorKind.RULE_VIOLATION, "RATE_NOTE_EXCEEDS_INVOICE", "At " + AmountText.plain(rate) + "% only "
                        + AmountText.rupees(bucket.room()) + " of the invoice's value is left to adjust.", at + "taxable");
            }
            BigDecimal tax = amount.multiply(rate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal central = invoice.interState() ? BigDecimal.ZERO : tax.divide(TWO, 2, RoundingMode.HALF_UP);
            lines.add(new RateNoteLine.Tax(rate.setScale(4, RoundingMode.UNNECESSARY), amount.setScale(2, RoundingMode.UNNECESSARY),
                    central, invoice.interState() ? BigDecimal.ZERO : tax.subtract(central),
                    invoice.interState() ? tax : BigDecimal.ZERO));
        }
        return lines;
    }

    private static NoteTotals totals(List<RateNoteLine.Tax> lines) {
        BigDecimal taxable = sum(lines, RateNoteLine.Tax::taxable);
        BigDecimal cgst = sum(lines, RateNoteLine.Tax::cgst);
        BigDecimal sgst = sum(lines, RateNoteLine.Tax::sgst);
        BigDecimal igst = sum(lines, RateNoteLine.Tax::igst);
        return new NoteTotals(taxable, cgst, sgst, igst, BigDecimal.ZERO, BigDecimal.ZERO,
                taxable.add(cgst).add(sgst).add(igst));
    }

    private static BigDecimal sum(List<RateNoteLine.Tax> lines, Function<RateNoteLine.Tax, BigDecimal> part) {
        return lines.stream().map(part).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Rates rates(UUID tenantId, String side, UUID invoiceId) {
        boolean sale = SALE.equals(side);
        List<RateNoteLineRepository.BilledRate> billed = sale ? noteLines.soldRates(tenantId, invoiceId)
                : noteLines.boughtRates(tenantId, invoiceId);
        Map<BigDecimal, BigDecimal> taken = (sale ? noteLines.creditedRates(tenantId, invoiceId)
                : noteLines.debitedRates(tenantId, invoiceId)).stream().collect(Collectors.toMap(
                        r -> r.getGstRate().stripTrailingZeros(), RateNoteLineRepository.RateValue::getTaxable));
        return new Rates(billed.stream().map(b -> new Bucket(b.getGstRate(), b.getTaxable(),
                taken.getOrDefault(b.getGstRate().stripTrailingZeros(), BigDecimal.ZERO))).toList(),
                billed.stream().anyMatch(b -> b.getIgst().signum() > 0));
    }

    /** At least one id: the queries need a list that is not empty. */
    private Collection<UUID> usable(UUID tenantId) {
        Collection<UUID> ids = branches.usable(tenantId).stream().map(BranchSummary::id).collect(Collectors.toSet());
        return ids.isEmpty() ? List.of(new UUID(0, 0)) : ids;
    }

    private SoldBill soldBill(UUID tenantId, UUID id) {
        return soldBills.findPosted(tenantId, usable(tenantId), id).orElseThrow(RateNoteService::invoiceNotFound);
    }

    private BoughtBill boughtBill(UUID tenantId, UUID id) {
        return boughtBills.findPosted(tenantId, usable(tenantId), id).orElseThrow(RateNoteService::invoiceNotFound);
    }

    private RateNoteDetailResponse byKey(UUID tenantId, String side, UUID key) {
        return SALE.equals(side)
                ? creditNotes.findByTenantIdAndIdempotencyKeyAndRateDifferenceTrue(tenantId, key)
                        .map(n -> detail(tenantId, n)).orElse(null)
                : debitNotes.findByTenantIdAndIdempotencyKeyAndRateDifferenceTrue(tenantId, key)
                        .map(n -> detail(tenantId, n)).orElse(null);
    }

    private RateNoteDetailResponse detail(UUID tenantId, String side, UUID id) {
        return SALE.equals(side)
                ? detail(tenantId, creditNotes.findByTenantIdAndIdAndRateDifferenceTrue(tenantId, id)
                        .orElseThrow(RateNoteService::notFound))
                : detail(tenantId, debitNotes.findByTenantIdAndIdAndRateDifferenceTrue(tenantId, id)
                        .orElseThrow(RateNoteService::notFound));
    }

    private RateNoteDetailResponse detail(UUID tenantId, SalesCreditNote note) {
        requireBranch(tenantId, note);
        return new RateNoteDetailResponse(mapper.toSummary(note), noteLines
                .findByTenantIdAndCreditNoteIdOrderByLineNo(tenantId, note.getId()).stream().map(mapper::toLine).toList());
    }

    private RateNoteDetailResponse detail(UUID tenantId, PurchaseDebitNote note) {
        requireBranch(tenantId, note);
        return new RateNoteDetailResponse(mapper.toSummary(note), noteLines
                .findByTenantIdAndDebitNoteIdOrderByLineNo(tenantId, note.getId()).stream().map(mapper::toLine).toList());
    }

    private void requireBranch(UUID tenantId, RateNote note) {
        if (!usable(tenantId).contains(note.getPlace().getId())) {
            throw notFound();
        }
    }

    private RateNoteInvoiceResponse invoice(UUID tenantId, String side, RateNoteBill bill) {
        Rates rates = rates(tenantId, side, bill.getId());
        return mapper.toInvoice(bill, side, rates.interState() ? "IGST" : "CGST_SGST", rates.buckets().stream()
                .map(b -> mapper.toBucket(b.gstRate(), b.taxable(), b.noted(), b.room().max(BigDecimal.ZERO))).toList());
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    /** No goods come back with a rate difference, so there is nothing to exchange. */
    private Stream<LookupLists.LookupItem> settleModes() {
        return lookups.options(SETTLE_MODES).stream().filter(mode -> !"EXCHANGE".equals(mode.code()));
    }

    private static String filter(String text) {
        return text == null || text.isBlank() ? ALL : text.trim().toUpperCase(Locale.ROOT);
    }

    private static String side(String text) {
        String side = text == null ? "" : text.trim().toUpperCase(Locale.ROOT);
        if (!side.equals(SALE) && !side.equals(PURCHASE)) {
            throw bad(ErrorKind.INVALID, "RATE_NOTE_SIDE_INVALID", "Side must be SALE or PURCHASE.", "side");
        }
        return side;
    }

    private static String contains(String q) {
        String search = q == null ? "" : SearchText.tidy(q);
        if (!search.isEmpty() && search.length() < MIN_SEARCH) {
            throw bad(ErrorKind.INVALID, "RATE_NOTE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.", "q");
        }
        return search.isEmpty() ? "%" : SearchText.contains(search);
    }

    private static String reason(String text, String message, String field) {
        String reason = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        if (reason.isEmpty() || reason.length() > NOTES_MAX || CONTROL.matcher(reason).find()) {
            throw bad(ErrorKind.INVALID, "RATE_NOTE_REASON_INVALID", message, field);
        }
        return reason;
    }

    private static BigDecimal decimal(String text, int scale) {
        try {
            BigDecimal v = new BigDecimal(text == null ? "" : text.trim());
            return v.scale() <= scale ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "RATE_NOTE_NOT_FOUND", "This note doesn't exist.");
    }

    private static MarunthagamException invoiceNotFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "RATE_NOTE_INVOICE_NOT_FOUND",
                "This invoice doesn't exist, isn't posted, or is at a branch you don't work at.");
    }

    private static MarunthagamException bad(ErrorKind kind, String code, String message, String field) {
        return new MarunthagamException(kind, code, message).setProperty("field", field);
    }
}

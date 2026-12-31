package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.payment.api.CustomerOpenInvoices;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionEntry;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionEntry.Noted;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules.Figures;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules.Status;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionSheet;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionSheetLine;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionSheetLine.Bill;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentRules;
import com.setupsworks.marunthagam.modules.payment.dto.request.AddCollectionBillsRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.CancelCollectionSheetRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.CollectionBillRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.CollectionEntryRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.CreateCollectionSheetRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionOpenInvoicesResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionReportResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionSheetDetailResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionSheetOptionsResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionSheetPageResponse;
import com.setupsworks.marunthagam.modules.payment.mapper.AmountText;
import com.setupsworks.marunthagam.modules.payment.mapper.CollectionSheetMapper;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionEntryRepository;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionEntryRepository.Collected;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionSheetFilter;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionSheetLineRepository;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionSheetLineRepository.SheetBills;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionSheetLineRepository.Tagged;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionSheetRepository;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup.SalesmanRef;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/**
 * Collection tagging (WHS-21, /wholesale/collections). The controller checks the permission; tenant from the token only.
 *
 * <p>Rules this task set itself (Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>A sheet is numbered from the branch's "Collection sheet" series (COL), belongs to one salesman or collector
 * (an active one) and one branch, and holds posted sales invoices that still have an open amount. The open amount at
 * tagging time is what is assigned; the server reads it, never the client.</li>
 * <li>A bill is on at most one OPEN sheet at a time (a database index). Closing or cancelling a sheet frees its bills.</li>
 * <li>A collection entry is what the collector reports: an amount (at most what is still to collect on that bill),
 * a date between the sheet date and today, an optional reference and note. It never changes the invoice or the ledger;
 * the receipt recorded on the Receipts page is what settles the bill.</li>
 * <li>Entries can be added and removed, and bills added or removed (a bill with entries stays), only while the sheet is
 * OPEN. A sheet is closed when the round is over (shortfalls are not carried over by themselves) or cancelled with a
 * reason while it has no entries.</li>
 * </ul>
 */
@Service
public class CollectionSheetService {

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(CollectionSheetDetailResponse sheet, boolean replayed) {
    }

    private static final String DOC_TYPE = "COL";
    private static final int MIN_SEARCH = 2;
    private static final int MAX_PAGE_SIZE = 100;
    /** The index that keeps a bill on one open sheet. */
    private static final String ONE_OPEN_SHEET = "ux_collection_line_active_invoice";

    private final CollectionSheetRepository sheets;
    private final CollectionSheetLineRepository sheetLines;
    private final CollectionEntryRepository entries;
    private final CollectionSheetMapper mapper;
    private final SupplierPaymentProperties properties;
    private final CustomerOpenInvoices openInvoices;
    private final CustomerLookup customers;
    private final SalesmanLookup salesmen;
    private final AuditPeople people;
    private final BranchDirectory branches;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final AuditRecorder audit;
    private final Clock clock;

    CollectionSheetService(CollectionSheetRepository sheets, CollectionSheetLineRepository sheetLines,
            CollectionEntryRepository entries, CollectionSheetMapper mapper, SupplierPaymentProperties properties,
            CustomerOpenInvoices openInvoices, CustomerLookup customers, SalesmanLookup salesmen, AuditPeople people,
            BranchDirectory branches, FinancialYearLookup years, NumberSeriesFacade numbers, AuditRecorder audit,
            Clock clock) {
        this.sheets = sheets;
        this.sheetLines = sheetLines;
        this.entries = entries;
        this.mapper = mapper;
        this.properties = properties;
        this.openInvoices = openInvoices;
        this.customers = customers;
        this.salesmen = salesmen;
        this.people = people;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public CollectionSheetOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        return new CollectionSheetOptionsResponse(
                branches.branches(tenantId).stream().map(b -> new CollectionSheetOptionsResponse.Branch(b.id(),
                        b.name(), b.headOffice())).toList(),
                salesmen.activeSalesmen(tenantId).stream().map(s -> new CollectionSheetOptionsResponse.Salesman(s.id(),
                        s.code(), s.name())).toList(),
                Arrays.stream(Status.values()).map(Enum::name).toList(), properties.maxAllocations(),
                CollectionRules.NOTES_MAX, CollectionRules.REFERENCE_MAX, CollectionRules.ENTRY_NOTE_MAX,
                CollectionRules.REASON_MAX, LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public CollectionSheetPageResponse list(String status, UUID salesmanId, LocalDate from, LocalDate to, String q,
            int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        if (size < 1 || size > MAX_PAGE_SIZE || page < 0) {
            throw PaymentErrors.invalid("PAYMENT_COLLECTION_PAGE_INVALID",
                    "Page size must be 1 to " + MAX_PAGE_SIZE + " and the page 0 or more.");
        }
        String search = q == null || q.isBlank() ? null : q.trim();
        if (search != null && search.length() < MIN_SEARCH) {
            throw invalid("PAYMENT_SEARCH_TOO_SHORT", "Type at least " + MIN_SEARCH + " letters to search.", "q");
        }
        if (from != null && to != null) {
            requireRange(from, to);
        }
        Status only = status == null || status.isBlank() ? null : status(status);
        Map<UUID, String> names = salesmanNames(tenantId);
        Page<CollectionSheet> found = sheets.findAll(new CollectionSheetFilter(tenantId, only, salesmanId, from, to,
                search, named(names, search)).toSpecification(),
                Paging.at(page, size).withSort(CollectionSheetFilter.NEWEST));
        List<UUID> ids = found.map(CollectionSheet::getId).toList();
        Map<UUID, SheetBills> bills = ids.isEmpty() ? Map.of() : sheetLines.sumBySheet(tenantId, ids).stream()
                .collect(Collectors.toMap(SheetBills::getSheetId, Function.identity()));
        Map<UUID, BigDecimal> collected = ids.isEmpty() ? Map.of() : amounts(entries.sumBySheet(tenantId, ids));
        Map<UUID, String> branchNames = branchNames(tenantId);
        return new CollectionSheetPageResponse(found.stream().map(s -> {
            SheetBills b = bills.get(s.getId());
            return mapper.toSummary(s, branchNames.get(s.getBranchId()), names.get(s.getSalesmanId()),
                    b == null ? 0 : Math.toIntExact(b.getBills()), new Figures(b == null ? BigDecimal.ZERO : b.getAssigned(),
                            collected.getOrDefault(s.getId(), BigDecimal.ZERO)));
        }).toList(), page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public CollectionSheetDetailResponse get(UUID id) {
        return detail(sheets.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(CollectionSheetService::notFound));
    }

    /** A customer's open bills, each with the number of the open sheet it is on already (null when free). */
    @Transactional(readOnly = true)
    public CollectionOpenInvoicesResponse openFor(UUID customerId) {
        UUID tenantId = TenantContext.requireTenantId();
        CustomerRef customer = customer(tenantId, customerId);
        List<CustomerOpenInvoices.Open> open = openInvoices.openInvoices(tenantId, customerId).stream()
                .filter(o -> o.open().signum() > 0).toList();
        Map<UUID, String> taken = onOpenSheets(tenantId, open.stream().map(CustomerOpenInvoices.Open::invoiceId).toList());
        return new CollectionOpenInvoicesResponse(customerId, customer.name(), open.stream()
                .map(o -> new CollectionOpenInvoicesResponse.Invoice(o.invoiceId(), o.branchId(), o.docNo(), o.docDate(),
                        o.dueDate(), AmountText.two(o.open()), taken.get(o.invoiceId()))).toList());
    }

    /** Assigned and collected per salesman, by name. Without dates: this month up to today. */
    @Transactional(readOnly = true)
    public CollectionReportResponse report(LocalDate from, LocalDate to, UUID salesmanId) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate end = to == null ? LocalDate.now(clock) : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        requireRange(start, end);
        Map<UUID, CollectionSheetRepository.SalesmanBills> given = sheets.sumBySalesman(tenantId, start, end).stream()
                .collect(Collectors.toMap(CollectionSheetRepository.SalesmanBills::getSalesmanId, Function.identity()));
        Map<UUID, BigDecimal> collected = amounts(entries.sumBySalesman(tenantId, start, end));
        List<CollectionReportResponse.Row> rows = new ArrayList<>();
        BigDecimal allAssigned = BigDecimal.ZERO;
        BigDecimal allCollected = BigDecimal.ZERO;
        for (SalesmanRef salesman : salesmen.salesmen(tenantId)) {
            var g = given.get(salesman.id());
            if (g == null || salesmanId != null && !salesmanId.equals(salesman.id())) {
                continue;
            }
            Figures f = new Figures(Decimals.orZero(g.getAssigned()),
                    collected.getOrDefault(salesman.id(), BigDecimal.ZERO));
            rows.add(new CollectionReportResponse.Row(salesman.id(), salesman.name(), g.getSheets(), g.getBills(),
                    AmountText.two(f.assigned()), AmountText.two(f.collected()), AmountText.two(f.remaining()),
                    CollectionRules.percent(f.assigned(), f.collected())));
            allAssigned = allAssigned.add(f.assigned());
            allCollected = allCollected.add(f.collected());
        }
        Figures all = new Figures(allAssigned, allCollected);
        return new CollectionReportResponse(start, end, rows, AmountText.two(all.assigned()),
                AmountText.two(all.collected()), AmountText.two(all.remaining()),
                CollectionRules.percent(all.assigned(), all.collected()));
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(CreateCollectionSheetRequest in, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        if (idempotencyKey != null) {
            sheets.lock("collection_sheet:key:" + tenantId + ":" + idempotencyKey);
            Optional<CollectionSheet> earlier = sheets.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey);
            if (earlier.isPresent()) {
                return replay(earlier.get(), in);
            }
        }
        String notes = text(in.notes(), CollectionRules.NOTES_MAX, "PAYMENT_COLLECTION_NOTES_INVALID",
                "Notes can be up to " + CollectionRules.NOTES_MAX + " characters.", "notes");
        SalesmanRef salesman = activeSalesman(tenantId, in.salesmanId());
        BranchSummary branch = branch(tenantId, in.branchId());
        List<Bill> bills = tagged(tenantId, in.invoices(), Set.of());
        LocalDate today = LocalDate.now(clock);
        UUID fyId = years.forBranchOn(branch.id(), today).orElseThrow(() -> PaymentErrors.refused(
                "PAYMENT_COLLECTION_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(branch.id(), DOC_TYPE, fyId, null).number();
        Instant now = clock.instant();
        CollectionSheet sheet = sheets.saveAndFlush(new CollectionSheet(tenantId, new CollectionSheet.Facts(branch.id(),
                fyId, docNo, today, salesman.id(), notes, idempotencyKey), userId(), now));
        addLines(sheet, 1, bills, now);
        CollectionSheetDetailResponse made = detail(sheet);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COLLECTION_SHEET, sheet.getId(),
                "Collection sheet " + docNo + " for " + salesman.name() + " with " + bills.size() + " bills")
                .after(Map.of("docNo", docNo, "salesman", salesman.name(), "bills", bills.size(),
                        "assigned", made.assigned())));
        return new Created(made, false);
    }

    @Transactional
    public CollectionSheetDetailResponse addBills(UUID id, AddCollectionBillsRequest in, long version) {
        CollectionSheet sheet = lockOpen(id, version);
        List<CollectionSheetLine> have = lines(sheet);
        if (have.size() + in.invoices().size() > properties.maxAllocations()) {
            throw tooMany();
        }
        List<Bill> bills = tagged(sheet.getTenantId(), in.invoices(),
                have.stream().map(CollectionSheetLine::getInvoiceId).collect(Collectors.toSet()));
        Instant now = clock.instant();
        addLines(sheet, have.stream().mapToInt(CollectionSheetLine::getLineNo).max().orElse(0) + 1, bills, now);
        changed(sheet, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COLLECTION_SHEET, id,
                "Added " + bills.size() + " bills to collection sheet " + sheet.getDocNo()));
        return detail(sheet);
    }

    @Transactional
    public CollectionSheetDetailResponse removeBill(UUID id, UUID lineId, long version) {
        CollectionSheet sheet = lockOpen(id, version);
        List<CollectionSheetLine> have = lines(sheet);
        CollectionSheetLine line = have.stream().filter(l -> l.getId().equals(lineId)).findFirst()
                .orElseThrow(CollectionSheetService::lineNotFound);
        if (collectedByLine(entries(sheet)).containsKey(lineId)) {
            throw PaymentErrors.conflict("PAYMENT_COLLECTION_LINE_HAS_ENTRIES",
                    "Collections are noted against this bill. Remove them first, or close the sheet.");
        }
        if (have.size() <= 1) {
            throw PaymentErrors.refused("PAYMENT_COLLECTION_LAST_LINE",
                    "A sheet needs at least one bill. Cancel the sheet instead.");
        }
        sheetLines.delete(line);
        changed(sheet, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COLLECTION_SHEET, id,
                "Removed bill " + line.getInvoiceNo() + " from collection sheet " + sheet.getDocNo()));
        return detail(sheet);
    }

    @Transactional
    public CollectionSheetDetailResponse addEntry(UUID id, CollectionEntryRequest in, long version) {
        CollectionSheet sheet = lockOpen(id, version);
        BigDecimal amount = PaymentRules.positiveMoney(in.amount()).orElseThrow(() -> invalid(
                "PAYMENT_COLLECTION_AMOUNT_INVALID", "Enter an amount above 0, with up to 4 decimals.", "amount"));
        String reference = text(in.reference(), CollectionRules.REFERENCE_MAX, "PAYMENT_COLLECTION_REFERENCE_INVALID",
                "The reference can be up to " + CollectionRules.REFERENCE_MAX + " characters.", "reference");
        String note = text(in.note(), CollectionRules.ENTRY_NOTE_MAX, "PAYMENT_COLLECTION_NOTE_INVALID",
                "The note can be up to " + CollectionRules.ENTRY_NOTE_MAX + " characters.", "note");
        LocalDate on = in.collectedOn();
        if (on == null || on.isAfter(LocalDate.now(clock)) || on.isBefore(sheet.getSheetDate())) {
            throw refused("PAYMENT_COLLECTION_DATE_INVALID",
                    "The collection date must be between the sheet date and today.", "collectedOn");
        }
        CollectionSheetLine line = lines(sheet).stream().filter(l -> l.getId().equals(in.lineId())).findFirst()
                .orElseThrow(() -> lineNotFound().setProperty("field", "lineId"));
        Figures figures = new Figures(line.getAssigned(),
                collectedByLine(entries(sheet)).getOrDefault(line.getId(), BigDecimal.ZERO));
        if (!CollectionRules.fits(figures, amount)) {
            throw refused("PAYMENT_COLLECTION_AMOUNT_EXCEEDS", "Only " + AmountText.two(figures.remaining())
                    + " is still to collect on bill " + line.getInvoiceNo() + ".", "amount");
        }
        Instant now = clock.instant();
        CollectionEntry entry = entries.saveAndFlush(
                new CollectionEntry(line, new Noted(amount, on, reference, note), userId(), now));
        changed(sheet, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COLLECTION_SHEET, id, "Noted "
                + AmountText.two(amount) + " collected on bill " + line.getInvoiceNo() + " (sheet " + sheet.getDocNo()
                + ")").after(Map.of("entryId", entry.getId().toString(), "invoice", line.getInvoiceNo(), "amount",
                        AmountText.two(amount))));
        return detail(sheet);
    }

    @Transactional
    public CollectionSheetDetailResponse removeEntry(UUID id, UUID entryId, long version) {
        CollectionSheet sheet = lockOpen(id, version);
        CollectionEntry entry = entries.findByTenantIdAndSheetIdAndId(sheet.getTenantId(), id, entryId).orElseThrow(() ->
                PaymentErrors.notFound("PAYMENT_COLLECTION_ENTRY_NOT_FOUND", "This collection entry doesn't exist."));
        entries.delete(entry);
        changed(sheet, clock.instant());
        String amount = AmountText.two(entry.getAmount());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COLLECTION_SHEET, id,
                "Removed a collection entry of " + amount + " from sheet " + sheet.getDocNo())
                .before(Map.of("entryId", entryId.toString(), "amount", amount)));
        return detail(sheet);
    }

    @Transactional
    public CollectionSheetDetailResponse close(UUID id, long version) {
        CollectionSheet sheet = lockOpen(id, version);
        sheet.close(userId(), clock.instant());
        sheets.saveAndFlush(sheet);
        sheetLines.release(sheet.getTenantId(), id);
        CollectionSheetDetailResponse after = detail(sheet);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COLLECTION_SHEET, id,
                "Closed collection sheet " + sheet.getDocNo()).before(Map.of("status", "OPEN"))
                .after(Map.of("status", "CLOSED", "assigned", after.assigned(), "collected", after.collected())));
        return after;
    }

    @Transactional
    public CollectionSheetDetailResponse cancel(UUID id, CancelCollectionSheetRequest in, long version) {
        CollectionSheet sheet = lockOpen(id, version);
        String reason = PaymentRules.tidy(in.reason());
        if (reason == null || reason.length() > CollectionRules.REASON_MAX || PaymentRules.hasControl(reason)) {
            throw invalid("PAYMENT_COLLECTION_REASON_INVALID",
                    "Say why you are cancelling, in up to " + CollectionRules.REASON_MAX + " characters.", "reason");
        }
        if (!entries(sheet).isEmpty()) {
            throw PaymentErrors.conflict("PAYMENT_COLLECTION_HAS_ENTRIES",
                    "Collections are noted on this sheet. Close it instead of cancelling.");
        }
        sheet.cancel(reason, userId(), clock.instant());
        sheets.saveAndFlush(sheet);
        sheetLines.release(sheet.getTenantId(), id);
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.COLLECTION_SHEET, id,
                "Cancelled collection sheet " + sheet.getDocNo()).before(Map.of("status", "OPEN"))
                .after(Map.of("status", "CANCELLED", "reason", reason)));
        return detail(sheet);
    }

    // ------------------------------------------------------------------ helpers

    private Created replay(CollectionSheet earlier, CreateCollectionSheetRequest in) {
        if (!earlier.getSalesmanId().equals(in.salesmanId()) || lines(earlier).size() != in.invoices().size()) {
            throw PaymentErrors.refused("COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different collection sheet.");
        }
        return new Created(detail(earlier), true);
    }

    /** The sheet, locked until the transaction ends, at the version the caller saw and still open. */
    private CollectionSheet lockOpen(UUID id, long version) {
        CollectionSheet sheet = sheets.findForUpdate(TenantContext.requireTenantId(), id)
                .orElseThrow(CollectionSheetService::notFound);
        if (sheet.getVersion() != version) {
            throw PaymentErrors.stale();
        }
        if (!sheet.getStatus().isOpen()) {
            throw PaymentErrors.conflict("PAYMENT_COLLECTION_NOT_OPEN",
                    "This sheet is " + sheet.getStatus().name().toLowerCase(Locale.ROOT) + " and can't be changed.");
        }
        return sheet;
    }

    private void changed(CollectionSheet sheet, Instant now) {
        sheet.contentChanged(userId(), now);
        sheets.saveAndFlush(sheet);
    }

    private void addLines(CollectionSheet sheet, int firstLineNo, List<Bill> bills, Instant now) {
        List<CollectionSheetLine> made = new ArrayList<>();
        for (Bill bill : bills) {
            made.add(new CollectionSheetLine(sheet, firstLineNo + made.size(), bill, userId(), now));
        }
        try {
            sheetLines.saveAllAndFlush(made);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(ONE_OPEN_SHEET)) {
                throw PaymentErrors.conflict("PAYMENT_COLLECTION_BILL_TAKEN",
                        "One of these bills was just put on another open sheet. Reload and choose again.");
            }
            throw e;
        }
    }

    /** Checks the chosen bills and reads their open amounts from the books (never from the client). */
    private List<Bill> tagged(UUID tenantId, List<CollectionBillRequest> chosen, Set<UUID> alreadyOnSheet) {
        if (chosen.size() > properties.maxAllocations()) {
            throw tooMany();
        }
        Set<UUID> seen = new HashSet<>(alreadyOnSheet);
        Map<UUID, CustomerRef> known = new HashMap<>();
        Map<UUID, Map<UUID, CustomerOpenInvoices.Open>> openOf = new HashMap<>();
        Map<UUID, String> taken = onOpenSheets(tenantId, chosen.stream().map(CollectionBillRequest::invoiceId).toList());
        List<Bill> bills = new ArrayList<>();
        for (CollectionBillRequest c : chosen) {
            if (!seen.add(c.invoiceId())) {
                throw refused("PAYMENT_COLLECTION_DUPLICATE_BILL", "A bill can be on a sheet once.", "invoices");
            }
            CustomerRef customer = known.computeIfAbsent(c.customerId(), id -> customer(tenantId, id));
            CustomerOpenInvoices.Open bill = openOf.computeIfAbsent(c.customerId(), id ->
                    openInvoices.openInvoices(tenantId, id).stream().collect(Collectors.toMap(
                            CustomerOpenInvoices.Open::invoiceId, Function.identity(), (a, b) -> a))).get(c.invoiceId());
            if (bill == null || bill.open().signum() <= 0) {
                throw refused("PAYMENT_COLLECTION_BILL_NOT_OPEN",
                        "This bill has nothing left to collect for " + customer.name() + ".", "invoices");
            }
            if (taken.containsKey(bill.invoiceId())) {
                throw refused("PAYMENT_COLLECTION_BILL_TAKEN", "Bill " + bill.docNo() + " is already on open sheet "
                        + taken.get(bill.invoiceId()) + ".", "invoices");
            }
            bills.add(new Bill(c.customerId(), bill.invoiceId(), bill.docNo(), bill.docDate(), bill.dueDate(),
                    bill.open().setScale(4, RoundingMode.HALF_UP)));
        }
        return bills;
    }

    private Map<UUID, String> onOpenSheets(UUID tenantId, Collection<UUID> invoiceIds) {
        return invoiceIds.isEmpty() ? Map.of() : sheetLines.findOnOpenSheets(tenantId, invoiceIds).stream()
                .collect(Collectors.toMap(Tagged::getInvoiceId, Tagged::getDocNo, (a, b) -> a));
    }

    private CustomerRef customer(UUID tenantId, UUID id) {
        return customers.find(tenantId, id).orElseThrow(() ->
                PaymentErrors.notFound("PAYMENT_COLLECTION_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
    }

    private SalesmanRef activeSalesman(UUID tenantId, UUID id) {
        SalesmanRef s = salesmen.find(tenantId, id).orElseThrow(() ->
                PaymentErrors.notFound("PAYMENT_COLLECTION_SALESMAN_NOT_FOUND", "This salesman doesn't exist."));
        if (!s.active()) {
            throw refused("PAYMENT_COLLECTION_SALESMAN_INACTIVE",
                    s.name() + " is not active, so bills can't be tagged to them.", "salesmanId");
        }
        return s;
    }

    private BranchSummary branch(UUID tenantId, UUID branchId) {
        List<BranchSummary> all = branches.branches(tenantId);
        if (branchId == null) {
            if (all.size() == 1) {
                return all.getFirst();
            }
            throw invalid("PAYMENT_COLLECTION_BRANCH_REQUIRED", "Choose the branch the sheet belongs to.", "branchId");
        }
        return all.stream().filter(b -> b.id().equals(branchId)).findFirst().orElseThrow(() ->
                invalid("PAYMENT_COLLECTION_BRANCH_INVALID", "Choose one of your branches.", "branchId"));
    }

    private List<CollectionSheetLine> lines(CollectionSheet sheet) {
        return sheetLines.findByTenantIdAndSheetIdOrderByLineNo(sheet.getTenantId(), sheet.getId());
    }

    private List<CollectionEntry> entries(CollectionSheet sheet) {
        return entries.findByTenantIdAndSheetIdOrderByCollectedOnAscCreatedAtAscIdAsc(sheet.getTenantId(), sheet.getId());
    }

    private static Map<UUID, BigDecimal> collectedByLine(List<CollectionEntry> noted) {
        return noted.stream().collect(Collectors.toMap(CollectionEntry::getLineId, CollectionEntry::getAmount,
                BigDecimal::add));
    }

    private CollectionSheetDetailResponse detail(CollectionSheet sheet) {
        UUID tenantId = sheet.getTenantId();
        List<CollectionSheetLine> bills = lines(sheet);
        List<CollectionEntry> noted = entries(sheet);
        Map<UUID, BigDecimal> collected = collectedByLine(noted);
        Map<UUID, CollectionSheetLine> byId = bills.stream()
                .collect(Collectors.toMap(CollectionSheetLine::getId, Function.identity()));
        Map<UUID, String> customerNames = new HashMap<>();
        bills.forEach(l -> customerNames.computeIfAbsent(l.getCustomerId(),
                id -> customers.find(tenantId, id).map(CustomerRef::name).orElse(null)));
        Map<UUID, String> peopleNames = noted.isEmpty() ? Map.of() : people.names(tenantId);
        Figures all = new Figures(CollectionRules.sum(bills.stream().map(CollectionSheetLine::getAssigned).toList()),
                CollectionRules.sum(noted.stream().map(CollectionEntry::getAmount).toList()));
        return mapper.toDetail(sheet, branchNames(tenantId).get(sheet.getBranchId()),
                salesmen.find(tenantId, sheet.getSalesmanId()).map(SalesmanRef::name).orElse(null), all,
                bills.stream().map(l -> mapper.toLine(l, customerNames.get(l.getCustomerId()),
                        new Figures(l.getAssigned(), collected.getOrDefault(l.getId(), BigDecimal.ZERO)))).toList(),
                noted.stream().map(e -> {
                    CollectionSheetLine l = byId.get(e.getLineId());
                    return mapper.toEntry(e, l.getInvoiceNo(), customerNames.get(l.getCustomerId()),
                            peopleNames.get(e.getRecordedBy()));
                }).toList());
    }

    private Map<UUID, String> salesmanNames(UUID tenantId) {
        return salesmen.salesmen(tenantId).stream().collect(Collectors.toMap(SalesmanRef::id, SalesmanRef::name));
    }

    private static List<UUID> named(Map<UUID, String> names, String search) {
        if (search == null) {
            return List.of();
        }
        String part = search.toLowerCase(Locale.ROOT);
        return names.entrySet().stream().filter(e -> e.getValue().toLowerCase(Locale.ROOT).contains(part))
                .map(Map.Entry::getKey).toList();
    }

    private Map<UUID, String> branchNames(UUID tenantId) {
        return branches.branches(tenantId).stream().collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
    }

    private static Map<UUID, BigDecimal> amounts(List<Collected> sums) {
        return sums.stream().collect(Collectors.toMap(Collected::getId, Collected::getAmount));
    }

    private static void requireRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw PaymentErrors.invalid("PAYMENT_COLLECTION_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
    }

    private static String text(String raw, int max, String code, String message, String field) {
        String t = PaymentRules.tidy(raw);
        if (t != null && (t.length() > max || PaymentRules.hasControl(t))) {
            throw invalid(code, message, field);
        }
        return t;
    }

    private static Status status(String raw) {
        try {
            return Status.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw invalid("PAYMENT_COLLECTION_STATUS_INVALID", "Status must be OPEN, CLOSED or CANCELLED.", "status");
        }
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException tooMany() {
        return invalid("PAYMENT_COLLECTION_TOO_MANY_BILLS",
                "A collection sheet can hold a limited number of bills. Split it into two sheets.", "invoices");
    }

    private static MarunthagamException notFound() {
        return PaymentErrors.notFound("PAYMENT_COLLECTION_NOT_FOUND", "This collection sheet doesn't exist.");
    }

    private static MarunthagamException lineNotFound() {
        return PaymentErrors.notFound("PAYMENT_COLLECTION_LINE_NOT_FOUND", "This bill isn't on the sheet.");
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        return PaymentErrors.invalid(code, message).setProperty("field", field);
    }

    private static MarunthagamException refused(String code, String message, String field) {
        return PaymentErrors.refused(code, message).setProperty("field", field);
    }
}

package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.payment.api.CustomerOpenInvoices;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules.Figures;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules.Status;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentRules;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionSheetStore;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionSheetStore.Entry;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionSheetStore.Header;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionSheetStore.Line;
import com.setupsworks.marunthagam.modules.payment.repository.CollectionSheetStore.NewLine;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup.SalesmanRef;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Collection tagging (WHS-21, /wholesale/collections). Reading needs {@code payment.collection.view}; everything that
 * changes a sheet needs {@code payment.collection.manage}. Tenant from the token only.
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

    public static final String VIEW = "payment.collection.view";
    public static final String MANAGE = "payment.collection.manage";
    private static final String DOC_TYPE = "COL";
    private static final int MIN_SEARCH = 2;
    private static final int MAX_PAGE_SIZE = 100;

    private final CollectionSheetStore store;
    private final SupplierPaymentProperties properties;
    private final CustomerOpenInvoices openInvoices;
    private final CustomerLookup customers;
    private final SalesmanLookup salesmen;
    private final BranchDirectory branches;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CollectionSheetService(CollectionSheetStore store, SupplierPaymentProperties properties,
            CustomerOpenInvoices openInvoices, CustomerLookup customers, SalesmanLookup salesmen,
            BranchDirectory branches, FinancialYearLookup years, NumberSeriesFacade numbers,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.openInvoices = openInvoices;
        this.customers = customers;
        this.salesmen = salesmen;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive

    @Schema(name = "CollectionSheetSummary")
    public record Summary(UUID id, UUID branchId, String branchName, String docNo, LocalDate sheetDate, UUID salesmanId,
            String salesmanName, String status, int lineCount, String assigned, String collected, String remaining,
            long version) {
    }

    @Schema(name = "CollectionSheetPage")
    public record SheetPage(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "CollectionSheetLine")
    public record LineView(UUID id, int lineNo, UUID customerId, String customerName, UUID invoiceId, String invoiceNo,
            LocalDate invoiceDate, LocalDate dueDate, String assigned, String collected, String remaining) {
    }

    @Schema(name = "CollectionSheetEntry")
    public record EntryView(UUID id, UUID lineId, String invoiceNo, String customerName, String amount,
            LocalDate collectedOn, String reference, String note, UUID recordedBy, String recordedByName) {
    }

    @Schema(name = "CollectionSheetDetail")
    public record Detail(UUID id, UUID branchId, String branchName, String docNo, LocalDate sheetDate, UUID salesmanId,
            String salesmanName, String notes, String status, Instant closedAt, Instant cancelledAt,
            String cancelReason, String assigned, String collected, String remaining, long version,
            List<LineView> lines, List<EntryView> entries) {
    }

    @Schema(name = "CollectionSheetCreated")
    public record Created(Detail sheet, boolean replayed) {
    }

    @Schema(name = "CollectionBranchOption")
    public record BranchOption(UUID id, String name, boolean headOffice) {
    }

    @Schema(name = "CollectionSalesmanOption")
    public record SalesmanOption(UUID id, String code, String name) {
    }

    @Schema(name = "CollectionSheetOptions")
    public record Options(List<BranchOption> branches, List<SalesmanOption> salesmen, List<String> statuses,
            int maxLines, int notesMaxLength, int referenceMaxLength, int entryNoteMaxLength, int reasonMaxLength,
            LocalDate today) {
    }

    @Schema(name = "CollectionOpenInvoice")
    public record OpenInvoiceView(UUID invoiceId, UUID branchId, String docNo, LocalDate docDate, LocalDate dueDate,
            String open, String onSheet) {
    }

    @Schema(name = "CollectionOpenInvoices")
    public record OpenInvoices(UUID customerId, String customerName, List<OpenInvoiceView> items) {
    }

    @Schema(name = "CollectionReportRow")
    public record ReportRowView(UUID salesmanId, String salesmanName, long sheets, long bills, String assigned,
            String collected, String remaining, int percent) {
    }

    @Schema(name = "CollectionReport")
    public record Report(LocalDate from, LocalDate to, List<ReportRowView> rows, String assigned, String collected,
            String remaining, int percent) {
    }

    public record Tag(UUID customerId, UUID invoiceId) {
    }

    public record NewSheet(UUID salesmanId, UUID branchId, String notes, List<Tag> invoices) {
    }

    public record NewEntry(UUID lineId, String amount, LocalDate collectedOn, String reference, String note) {
    }

    public record Filters(String status, UUID salesmanId, LocalDate from, LocalDate to, String q) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return new Options(
                branches.branches(tenantId).stream().map(b -> new BranchOption(b.id(), b.name(), b.headOffice())).toList(),
                salesmen.activeSalesmen(tenantId).stream().map(s -> new SalesmanOption(s.id(), s.code(), s.name())).toList(),
                Arrays.stream(Status.values()).map(Enum::name).toList(), properties.maxAllocations(),
                CollectionRules.NOTES_MAX, CollectionRules.REFERENCE_MAX, CollectionRules.ENTRY_NOTE_MAX,
                CollectionRules.REASON_MAX, LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public SheetPage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (size < 1 || size > MAX_PAGE_SIZE || page < 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_PAGE_INVALID",
                    "Page size must be 1 to " + MAX_PAGE_SIZE + " and the page 0 or more.");
        }
        String search = f.q() == null ? null : f.q().trim();
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.").setProperty("field", "q");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        String status = f.status() == null || f.status().isBlank() ? null : status(f.status()).name();
        CollectionSheetStore.Filter filter = new CollectionSheetStore.Filter(status, f.salesmanId(), f.from(), f.to(),
                search == null ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                        .replace("_", "\\_") + "%");
        long total = store.count(tenantId, filter);
        long offset = (long) page * size;
        List<Summary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(CollectionSheetService::summary).toList();
        return new SheetPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    /** A customer's open bills, each with the number of the open sheet it is on already (null when free). */
    @Transactional(readOnly = true)
    public OpenInvoices openFor(UUID customerId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        CustomerLookup.CustomerRef customer = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PAYMENT_COLLECTION_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        List<CustomerOpenInvoices.Open> open = openInvoices.openInvoices(tenantId, customerId).stream()
                .filter(o -> o.open().signum() > 0).toList();
        Map<UUID, String> taken = store.openSheetOf(tenantId, open.stream().map(CustomerOpenInvoices.Open::invoiceId).toList());
        return new OpenInvoices(customerId, customer.name(), open.stream().map(o -> new OpenInvoiceView(o.invoiceId(),
                o.branchId(), o.docNo(), o.docDate(), o.dueDate(), money(o.open()), taken.get(o.invoiceId()))).toList());
    }

    @Transactional(readOnly = true)
    public Report report(LocalDate from, LocalDate to, UUID salesmanId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock);
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        if (start.isAfter(end)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        List<CollectionSheetStore.ReportRow> rows = store.report(tenantId, start, end, salesmanId);
        BigDecimal assigned = CollectionRules.sum(rows.stream().map(CollectionSheetStore.ReportRow::assigned).toList());
        BigDecimal collected = CollectionRules.sum(rows.stream().map(CollectionSheetStore.ReportRow::collected).toList());
        return new Report(start, end, rows.stream().map(r -> new ReportRowView(r.salesmanId(), r.salesmanName(),
                r.sheets(), r.bills(), money(r.assigned()), money(r.collected()),
                money(r.assigned().subtract(r.collected()).max(BigDecimal.ZERO)),
                CollectionRules.percent(r.assigned(), r.collected()))).toList(),
                money(assigned), money(collected), money(assigned.subtract(collected).max(BigDecimal.ZERO)),
                CollectionRules.percent(assigned, collected));
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(NewSheet cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        String notes = text(cmd.notes(), CollectionRules.NOTES_MAX, "PAYMENT_COLLECTION_NOTES_INVALID",
                "Notes can be up to " + CollectionRules.NOTES_MAX + " characters.", "notes");
        SalesmanRef salesman = activeSalesman(tenantId, cmd.salesmanId());
        BranchSummary branch = branch(tenantId, cmd.branchId());
        List<NewLine> lines = tagged(tenantId, cmd.invoices(), Set.of());
        LocalDate today = LocalDate.now(clock);
        UUID fyId = years.forBranchOn(branch.id(), today).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_COLLECTION_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(branch.id(), DOC_TYPE, fyId, null).number();
        UUID id;
        try {
            id = store.insert(new CollectionSheetStore.NewSheet(tenantId, branch.id(), fyId, docNo, today,
                    salesman.id(), notes, idempotencyKey, userId, clock.instant()), lines);
        } catch (DuplicateKeyException e) {
            Header earlier = idempotencyKey == null ? null : store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
            throw taken(e);
        }
        Detail sheet = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COLLECTION_SHEET, id,
                "Collection sheet " + docNo + " for " + salesman.name() + " with " + lines.size() + " bills")
                .after(Map.of("docNo", docNo, "salesman", salesman.name(), "bills", lines.size(),
                        "assigned", sheet.assigned())));
        return new Created(sheet, false);
    }

    @Transactional
    public Detail addBills(UUID id, List<Tag> invoices, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header sheet = find(tenantId, id, true);
        checkVersion(sheet, ifMatch);
        requireOpen(sheet);
        List<Line> have = store.lines(tenantId, id);
        if (have.size() + (invoices == null ? 0 : invoices.size()) > properties.maxAllocations()) {
            throw tooMany();
        }
        Set<UUID> already = new HashSet<>();
        have.forEach(l -> already.add(l.invoiceId()));
        List<NewLine> lines = tagged(tenantId, invoices, already);
        try {
            store.addLines(tenantId, id, store.nextLineNo(tenantId, id), lines, userId, clock.instant());
        } catch (DuplicateKeyException e) {
            throw taken(e);
        }
        store.touch(tenantId, id, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COLLECTION_SHEET, id,
                "Added " + lines.size() + " bills to collection sheet " + sheet.docNo()));
        return detail(tenantId, find(tenantId, id, false));
    }

    @Transactional
    public Detail removeBill(UUID id, UUID lineId, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header sheet = find(tenantId, id, true);
        checkVersion(sheet, ifMatch);
        requireOpen(sheet);
        Line line = store.findLine(tenantId, id, lineId, true).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PAYMENT_COLLECTION_LINE_NOT_FOUND", "This bill isn't on the sheet."));
        if (line.collected().signum() > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PAYMENT_COLLECTION_LINE_HAS_ENTRIES",
                    "Collections are noted against this bill. Remove them first, or close the sheet.");
        }
        if (store.lines(tenantId, id).size() <= 1) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_COLLECTION_LAST_LINE",
                    "A sheet needs at least one bill. Cancel the sheet instead.");
        }
        store.deleteLine(tenantId, lineId);
        store.touch(tenantId, id, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COLLECTION_SHEET, id,
                "Removed bill " + line.invoiceNo() + " from collection sheet " + sheet.docNo()));
        return detail(tenantId, find(tenantId, id, false));
    }

    @Transactional
    public Detail addEntry(UUID id, NewEntry cmd, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header sheet = find(tenantId, id, true);
        checkVersion(sheet, ifMatch);
        requireOpen(sheet);
        BigDecimal amount = PaymentRules.positiveMoney(cmd.amount()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_AMOUNT_INVALID",
                "Enter an amount above 0, with up to 4 decimals.").setProperty("field", "amount"));
        String reference = text(cmd.reference(), CollectionRules.REFERENCE_MAX, "PAYMENT_COLLECTION_REFERENCE_INVALID",
                "The reference can be up to " + CollectionRules.REFERENCE_MAX + " characters.", "reference");
        String note = text(cmd.note(), CollectionRules.ENTRY_NOTE_MAX, "PAYMENT_COLLECTION_NOTE_INVALID",
                "The note can be up to " + CollectionRules.ENTRY_NOTE_MAX + " characters.", "note");
        LocalDate today = LocalDate.now(clock);
        if (cmd.collectedOn() == null || cmd.collectedOn().isAfter(today) || cmd.collectedOn().isBefore(sheet.sheetDate())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_COLLECTION_DATE_INVALID",
                    "The collection date must be between the sheet date and today.").setProperty("field", "collectedOn");
        }
        Line line = store.findLine(tenantId, id, cmd.lineId(), true).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PAYMENT_COLLECTION_LINE_NOT_FOUND", "This bill isn't on the sheet.")
                .setProperty("field", "lineId"));
        if (!CollectionRules.fits(new Figures(line.assigned(), line.collected()), amount)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_COLLECTION_AMOUNT_EXCEEDS",
                    "Only " + money(new Figures(line.assigned(), line.collected()).remaining())
                            + " is still to collect on bill " + line.invoiceNo() + ".").setProperty("field", "amount");
        }
        UUID entryId = store.insertEntry(tenantId, id, line.id(), amount, cmd.collectedOn(), reference, note, userId,
                clock.instant());
        store.touch(tenantId, id, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COLLECTION_SHEET, id,
                "Noted " + money(amount) + " collected on bill " + line.invoiceNo() + " (sheet " + sheet.docNo() + ")")
                .after(Map.of("entryId", entryId.toString(), "invoice", line.invoiceNo(), "amount", money(amount))));
        return detail(tenantId, find(tenantId, id, false));
    }

    @Transactional
    public Detail removeEntry(UUID id, UUID entryId, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header sheet = find(tenantId, id, true);
        checkVersion(sheet, ifMatch);
        requireOpen(sheet);
        Entry entry = store.findEntry(tenantId, id, entryId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PAYMENT_COLLECTION_ENTRY_NOT_FOUND", "This collection entry doesn't exist."));
        store.deleteEntry(tenantId, entryId);
        store.touch(tenantId, id, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COLLECTION_SHEET, id,
                "Removed a collection entry of " + money(entry.amount()) + " from sheet " + sheet.docNo())
                .before(Map.of("entryId", entryId.toString(), "amount", money(entry.amount()))));
        return detail(tenantId, find(tenantId, id, false));
    }

    @Transactional
    public Detail close(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header sheet = find(tenantId, id, true);
        checkVersion(sheet, ifMatch);
        requireOpen(sheet);
        store.markClosed(tenantId, id, userId, clock.instant());
        Detail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COLLECTION_SHEET, id,
                "Closed collection sheet " + sheet.docNo()).before(Map.of("status", "OPEN"))
                .after(Map.of("status", "CLOSED", "assigned", after.assigned(), "collected", after.collected())));
        return after;
    }

    @Transactional
    public Detail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header sheet = find(tenantId, id, true);
        checkVersion(sheet, ifMatch);
        requireOpen(sheet);
        String reason = PaymentRules.tidy(reasonText);
        if (reason == null || reason.length() > CollectionRules.REASON_MAX || PaymentRules.hasControl(reason)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_REASON_INVALID",
                    "Say why you are cancelling, in up to " + CollectionRules.REASON_MAX + " characters.")
                    .setProperty("field", "reason");
        }
        if (sheet.collected().signum() > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PAYMENT_COLLECTION_HAS_ENTRIES",
                    "Collections are noted on this sheet. Close it instead of cancelling.");
        }
        store.markCancelled(tenantId, id, reason, userId, clock.instant());
        Detail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.COLLECTION_SHEET, id,
                "Cancelled collection sheet " + sheet.docNo()).before(Map.of("status", "OPEN"))
                .after(Map.of("status", "CANCELLED", "reason", reason)));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private Created replay(UUID tenantId, Header earlier, NewSheet cmd) {
        if (!earlier.salesmanId().equals(cmd.salesmanId()) || earlier.lineCount() != cmd.invoices().size()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different collection sheet.");
        }
        return new Created(detail(tenantId, earlier), true);
    }

    /** Validates the chosen bills and reads their open amounts from the books (never from the client). */
    private List<NewLine> tagged(UUID tenantId, List<Tag> tags, Set<UUID> alreadyOnSheet) {
        if (tags == null || tags.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_BILLS_REQUIRED",
                    "Choose at least one bill to tag.").setProperty("field", "invoices");
        }
        if (tags.size() > properties.maxAllocations()) {
            throw tooMany();
        }
        Set<UUID> seen = new HashSet<>();
        Map<UUID, Map<UUID, CustomerOpenInvoices.Open>> openByCustomer = new LinkedHashMap<>();
        Map<UUID, String> names = new LinkedHashMap<>();
        List<NewLine> lines = new ArrayList<>();
        List<UUID> ids = tags.stream().map(Tag::invoiceId).toList();
        Map<UUID, String> taken = store.openSheetOf(tenantId, ids);
        for (Tag tag : tags) {
            if (tag.customerId() == null || tag.invoiceId() == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_BILLS_REQUIRED",
                        "Each bill needs its customer and invoice.").setProperty("field", "invoices");
            }
            if (!seen.add(tag.invoiceId()) || alreadyOnSheet.contains(tag.invoiceId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_COLLECTION_DUPLICATE_BILL",
                        "A bill can be on a sheet once.").setProperty("field", "invoices");
            }
            CustomerLookup.CustomerRef customer = customers.find(tenantId, tag.customerId()).orElseThrow(() ->
                    new MarunthagamException(HttpStatus.NOT_FOUND, "PAYMENT_COLLECTION_CUSTOMER_NOT_FOUND",
                            "This customer doesn't exist."));
            names.put(customer.id(), customer.name());
            Map<UUID, CustomerOpenInvoices.Open> open = openByCustomer.computeIfAbsent(tag.customerId(), c ->
                    openInvoices.openInvoices(tenantId, c).stream().collect(java.util.stream.Collectors.toMap(
                            CustomerOpenInvoices.Open::invoiceId, o -> o, (a, b) -> a, LinkedHashMap::new)));
            CustomerOpenInvoices.Open bill = open.get(tag.invoiceId());
            if (bill == null || bill.open().signum() <= 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_COLLECTION_BILL_NOT_OPEN",
                        "This bill has nothing left to collect for " + customer.name() + ".")
                        .setProperty("field", "invoices");
            }
            if (taken.containsKey(bill.invoiceId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_COLLECTION_BILL_TAKEN",
                        "Bill " + bill.docNo() + " is already on open sheet " + taken.get(bill.invoiceId()) + ".")
                        .setProperty("field", "invoices");
            }
            lines.add(new NewLine(tag.customerId(), bill.invoiceId(), bill.docNo(), bill.docDate(), bill.dueDate(),
                    bill.open().setScale(4, RoundingMode.HALF_UP)));
        }
        return lines;
    }

    private static MarunthagamException tooMany() {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_TOO_MANY_BILLS",
                "A collection sheet can hold a limited number of bills. Split it into two sheets.")
                .setProperty("field", "invoices");
    }

    private static MarunthagamException taken(DuplicateKeyException e) {
        return new MarunthagamException(HttpStatus.CONFLICT, "PAYMENT_COLLECTION_BILL_TAKEN",
                "One of these bills was just put on another open sheet. Reload and choose again.");
    }

    private SalesmanRef activeSalesman(UUID tenantId, UUID id) {
        if (id == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_SALESMAN_REQUIRED",
                    "Choose the salesman or collector.").setProperty("field", "salesmanId");
        }
        SalesmanRef s = salesmen.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PAYMENT_COLLECTION_SALESMAN_NOT_FOUND", "This salesman doesn't exist."));
        if (!s.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_COLLECTION_SALESMAN_INACTIVE",
                    s.name() + " is not active, so bills can't be tagged to them.").setProperty("field", "salesmanId");
        }
        return s;
    }

    private BranchSummary branch(UUID tenantId, UUID branchId) {
        List<BranchSummary> all = branches.branches(tenantId);
        if (branchId == null) {
            if (all.size() == 1) {
                return all.get(0);
            }
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_BRANCH_REQUIRED",
                    "Choose the branch the sheet belongs to.").setProperty("field", "branchId");
        }
        return all.stream().filter(b -> b.id().equals(branchId)).findFirst().orElseThrow(() -> new MarunthagamException(
                HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_BRANCH_INVALID", "Choose one of your branches.")
                .setProperty("field", "branchId"));
    }

    private static String text(String raw, int max, String code, String message, String field) {
        String t = PaymentRules.tidy(raw);
        if (t != null && (t.length() > max || PaymentRules.hasControl(t))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
        }
        return t;
    }

    private static Status status(String raw) {
        try {
            return Status.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_COLLECTION_STATUS_INVALID",
                    "Status must be OPEN, CLOSED or CANCELLED.").setProperty("field", "status");
        }
    }

    private static void requireOpen(Header sheet) {
        if (!Status.valueOf(sheet.status()).isOpen()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PAYMENT_COLLECTION_NOT_OPEN",
                    "This sheet is " + sheet.status().toLowerCase(Locale.ROOT) + " and can't be changed.");
        }
    }

    private static void checkVersion(Header sheet, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != sheet.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PAYMENT_COLLECTION_NOT_FOUND", "This collection sheet doesn't exist."));
    }

    private Detail detail(UUID tenantId, Header h) {
        List<Line> lines = store.lines(tenantId, h.id());
        Map<UUID, Line> byId = new LinkedHashMap<>();
        lines.forEach(l -> byId.put(l.id(), l));
        List<LineView> lineViews = lines.stream().map(l -> new LineView(l.id(), l.lineNo(), l.customerId(),
                l.customerName(), l.invoiceId(), l.invoiceNo(), l.invoiceDate(), l.dueDate(), money(l.assigned()),
                money(l.collected()), money(new Figures(l.assigned(), l.collected()).remaining()))).toList();
        List<EntryView> entries = store.entries(tenantId, h.id()).stream().map(e -> {
            Line l = byId.get(e.lineId());
            return new EntryView(e.id(), e.lineId(), l == null ? null : l.invoiceNo(), l == null ? null : l.customerName(),
                    money(e.amount()), e.collectedOn(), e.reference(), e.note(), e.recordedBy(), e.recordedByName());
        }).toList();
        return new Detail(h.id(), h.branchId(), h.branchName(), h.docNo(), h.sheetDate(), h.salesmanId(),
                h.salesmanName(), h.notes(), h.status(), h.closedAt(), h.cancelledAt(), h.cancelReason(),
                money(h.assigned()), money(h.collected()), money(h.assigned().subtract(h.collected()).max(BigDecimal.ZERO)),
                h.version(), lineViews, entries);
    }

    private static Summary summary(Header h) {
        return new Summary(h.id(), h.branchId(), h.branchName(), h.docNo(), h.sheetDate(), h.salesmanId(),
                h.salesmanName(), h.status(), h.lineCount(), money(h.assigned()), money(h.collected()),
                money(h.assigned().subtract(h.collected()).max(BigDecimal.ZERO)), h.version());
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}

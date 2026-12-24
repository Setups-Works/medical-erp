package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.returns.domain.ReplacementRules;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementStore;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementStore.Capacity;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementStore.Counts;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementStore.Header;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementStore.Line;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementStore.NewLine;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementStore.Returnable;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Replacement management (RET-07, /returns/replacements). Goods a customer returned are replaced in kind instead of a credit note.
 * Reading needs {@code returns.replacement.view}; every change needs {@code returns.replacement.manage}. Tenant from the token only.
 *
 * <p>Rules this task set itself (R-70, builder's rules, Prakalya to confirm): a replacement is numbered from the branch's RPL series,
 * belongs to one customer and the branch of the returns it names, and promises quantities of lines of that customer's sales returns
 * (draft or posted, not cancelled); the quantity promised on live replacements never exceeds the quantity returned, so one return is
 * replaced or credited, not both. Goods go out on a posted invoice of the same customer whose lines are marked replacement (WHS-15);
 * recording that invoice here uses up its replacement quantity of the item, so one invoice line is never counted twice. A replacement
 * is FULFILLED when every line is fully replaced; it is cancelled with a reason while nothing has been supplied. It moves no stock and
 * no money: the replacement invoice does (stock ledger, GST).
 */
@Service
public class ReplacementService {

    public static final String VIEW = "returns.replacement.view";
    public static final String MANAGE = "returns.replacement.manage";
    private static final String DOC_TYPE = "RPL";
    private static final int MIN_SEARCH = 2;

    @Schema(name = "ReplacementOptions")
    public record Options(List<BranchRef> branches, List<String> statuses, int maxLines, int notesMaxLength, int reasonMaxLength, LocalDate today) {
    }

    public record BranchRef(UUID id, String name) {
    }

    @Schema(name = "ReplacementRow")
    public record Row(UUID id, String docNo, LocalDate docDate, String customerName, String status, int lines, String qtyDue, String qtyReplaced, long ageDays, long version) {
    }

    @Schema(name = "ReplacementSummary")
    public record Summary(long open, long fulfilled, long cancelled, String pendingQty) {
    }

    @Schema(name = "ReplacementPage")
    public record Page(List<Row> items, Summary summary, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "ReplacementLine")
    public record LineView(UUID id, int lineNo, UUID returnId, String returnNo, UUID itemId, String itemName, String qtyDue, String qtyReplaced, String remaining) {
    }

    @Schema(name = "ReplacementSupply")
    public record SupplyView(UUID id, UUID lineId, String itemName, UUID invoiceId, String invoiceNo, String qty, LocalDate suppliedOn) {
    }

    @Schema(name = "ReplacementDetail")
    public record Detail(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, UUID customerId, String customerName, String notes, String status, long ageDays, String qtyDue,
            String qtyReplaced, String cancelReason, List<LineView> lines, List<SupplyView> supplies, long version) {
    }

    @Schema(name = "ReplacementReturnLine")
    public record ReturnLine(UUID returnLineId, UUID returnId, String returnNo, LocalDate returnDate, UUID branchId, UUID itemId, String itemName, String returned, String promised, String available) {
    }

    @Schema(name = "ReplacementInvoiceOption")
    public record InvoiceOption(UUID invoiceId, String invoiceNo, LocalDate invoiceDate, List<InvoiceItem> items) {
    }

    @Schema(name = "ReplacementInvoiceItem")
    public record InvoiceItem(UUID itemId, String itemName, String free) {
    }

    public record NewReplacementLine(UUID returnLineId, String qty) {
    }

    public record NewReplacement(UUID customerId, String notes, List<NewReplacementLine> lines) {
    }

    public record SupplyLine(UUID lineId, String qty) {
    }

    public record Created(Detail replacement, boolean replayed) {
    }

    private final ReplacementStore store;
    private final CustomerLookup customers;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final int maxLines;

    ReplacementService(ReplacementStore store, CustomerLookup customers, ReturnBranches branches, BranchFiscalYear years, NumberSeriesFacade numbers, PermissionChecker permissions, AuditRecorder audit,
            Clock clock, @Value("${meno.returns.replacement.max-lines:50}") int maxLines) {
        this.store = store;
        this.customers = customers;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.maxLines = maxLines;
    }

    private static String q(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private static MarunthagamException err(HttpStatus status, String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(status, code, message);
        return field == null ? e : e.setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return err(HttpStatus.NOT_FOUND, "RETURNS_REPLACEMENT_NOT_FOUND", "This replacement doesn't exist.", null);
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return new Options(branches.usable(tenantId).stream().map(b -> new BranchRef(b.id(), b.name())).toList(), ReplacementRules.STATUSES, maxLines, ReplacementRules.NOTES_MAX, ReplacementRules.REASON_MAX, LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public Page list(String status, UUID customerId, String text, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = ReplacementRules.status(status);
        if (st != null && !"ALL".equals(st) && !ReplacementRules.STATUSES.contains(st)) {
            throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_STATUS_INVALID", "Choose open, fulfilled, cancelled or all.", "status");
        }
        String search = ReplacementRules.clean(text);
        if (search != null && search.length() < MIN_SEARCH) {
            throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_SEARCH_TOO_SHORT", "Type at least 2 letters to search.", "q");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.", "from");
        }
        String like = search == null ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String filter = st == null || "ALL".equals(st) ? null : st;
        long total = store.count(tenantId, filter, customerId, like, from, to);
        long offset = (long) page * size;
        LocalDate today = LocalDate.now(clock);
        List<Row> rows = offset >= total ? List.of() : store.page(tenantId, filter, customerId, like, from, to, (int) offset, size).stream()
                .map(r -> new Row(r.id(), r.docNo(), r.docDate(), r.customerName(), r.status(), r.lines(), q(r.qtyDue()), q(r.qtyReplaced()), ChronoUnit.DAYS.between(r.docDate(), today), r.version())).toList();
        Counts c = store.counts(tenantId);
        return new Page(rows, new Summary(c.open(), c.fulfilled(), c.cancelled(), q(c.pending())), page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, store.find(tenantId, id, false).orElseThrow(ReplacementService::notFound));
    }

    private Detail detail(UUID tenantId, Header h) {
        List<Line> lines = store.lines(tenantId, h.id());
        BigDecimal due = lines.stream().map(Line::qtyDue).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal done = lines.stream().map(Line::qtyReplaced).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Detail(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.customerId(), h.customerName(), h.notes(), h.status(), ChronoUnit.DAYS.between(h.docDate(), LocalDate.now(clock)), q(due), q(done), h.cancelReason(),
                lines.stream().map(l -> new LineView(l.id(), l.lineNo(), l.returnId(), l.returnNo(), l.itemId(), l.itemName(), q(l.qtyDue()), q(l.qtyReplaced()), q(l.qtyDue().subtract(l.qtyReplaced())))).toList(),
                store.supplies(tenantId, h.id()).stream().map(s -> new SupplyView(s.id(), s.lineId(), s.itemName(), s.invoiceId(), s.invoiceNo(), q(s.qty()), s.suppliedOn())).toList(), h.version());
    }

    /** The customer's returned lines that still have something left to promise. */
    @Transactional(readOnly = true)
    public List<ReturnLine> returnLines(UUID customerId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        activeCustomer(tenantId, customerId, false);
        return store.returnable(tenantId, customerId).stream().filter(r -> r.qty().compareTo(r.committed()) > 0)
                .map(r -> new ReturnLine(r.returnLineId(), r.returnId(), r.returnNo(), r.returnDate(), r.branchId(), r.itemId(), r.itemName(), q(r.qty()), q(r.committed()), q(r.qty().subtract(r.committed())))).toList();
    }

    /** Posted invoices of the customer with replacement quantity still free for the open lines of this replacement. */
    @Transactional(readOnly = true)
    public List<InvoiceOption> invoices(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = store.find(tenantId, id, false).orElseThrow(ReplacementService::notFound);
        List<UUID> items = store.lines(tenantId, id).stream().filter(l -> l.qtyReplaced().compareTo(l.qtyDue()) < 0).map(Line::itemId).distinct().toList();
        if (items.isEmpty() || !"OPEN".equals(h.status())) {
            return List.of();
        }
        Map<UUID, List<Capacity>> by = store.capacity(tenantId, h.customerId(), null, items).stream().filter(c -> c.flagged().compareTo(c.used()) > 0)
                .collect(Collectors.groupingBy(Capacity::invoiceId, java.util.LinkedHashMap::new, Collectors.toList()));
        return by.values().stream().map(cs -> new InvoiceOption(cs.get(0).invoiceId(), cs.get(0).invoiceNo(), cs.get(0).invoiceDate(),
                cs.stream().map(c -> new InvoiceItem(c.itemId(), c.itemName(), q(c.flagged().subtract(c.used())))).toList())).toList();
    }

    private CustomerLookup.CustomerRef activeCustomer(UUID tenantId, UUID customerId, boolean mustBeActive) {
        if (customerId == null) {
            throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_CUSTOMER_REQUIRED", "Choose the customer.", "customerId");
        }
        CustomerLookup.CustomerRef c = customers.find(tenantId, customerId).orElseThrow(() -> err(HttpStatus.NOT_FOUND, "RETURNS_REPLACEMENT_CUSTOMER_NOT_FOUND", "This customer doesn't exist.", "customerId"));
        if (mustBeActive && (!c.active() || c.merged())) {
            throw err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_CUSTOMER_INACTIVE", "This customer is inactive. Reactivate them first.", "customerId");
        }
        return c;
    }

    @Transactional
    public Created create(NewReplacement cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        String notes = ReplacementRules.clean(cmd.notes());
        if (notes != null && notes.length() > ReplacementRules.NOTES_MAX) {
            throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_NOTES_INVALID", "Notes can be up to " + ReplacementRules.NOTES_MAX + " characters.", "notes");
        }
        activeCustomer(tenantId, cmd.customerId(), true);
        List<NewReplacementLine> wanted = cmd.lines();
        if (wanted == null || wanted.isEmpty()) {
            throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_LINES_REQUIRED", "Choose at least one returned line to replace.", "lines");
        }
        if (wanted.size() > maxLines) {
            throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_TOO_MANY_LINES", "A replacement can have at most " + maxLines + " lines.", "lines");
        }
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < wanted.size(); i++) {
            NewReplacementLine l = wanted.get(i);
            if (l == null || l.returnLineId() == null) {
                throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_LINE_REQUIRED", "Choose the returned line.", "lines[" + i + "].returnLineId");
            }
            if (!seen.add(l.returnLineId())) {
                throw err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_DUPLICATE_LINE", "This returned line is already on the replacement. Change its quantity instead.", "lines[" + i + "].returnLineId");
            }
            if (ReplacementRules.qty(l.qty()) == null) {
                throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_QTY_INVALID", "Enter a quantity above 0 with up to 4 decimals.", "lines[" + i + "].qty");
            }
        }
        // Locked before the promised quantities are read, so two promises for the same return wait for each other.
        Map<UUID, Returnable> found = store.lockReturnLines(tenantId, cmd.customerId(), wanted.stream().map(NewReplacementLine::returnLineId).toList()).stream()
                .collect(Collectors.toMap(Returnable::returnLineId, Function.identity()));
        List<NewLine> rows = new ArrayList<>();
        UUID branchId = null;
        for (int i = 0; i < wanted.size(); i++) {
            NewReplacementLine l = wanted.get(i);
            Returnable r = found.get(l.returnLineId());
            if (r == null) {
                throw err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_LINE_NOT_RETURNED", "This line is not on a return of this customer.", "lines[" + i + "].returnLineId");
            }
            BigDecimal qty = ReplacementRules.qty(l.qty());
            if (qty.compareTo(r.qty().subtract(r.committed())) > 0) {
                throw err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_QTY_EXCEEDS_RETURNED", "Only " + q(r.qty().subtract(r.committed())) + " of " + r.itemName() + " on return " + r.returnNo() + " is left to replace.", "lines[" + i + "].qty");
            }
            if (branchId != null && !branchId.equals(r.branchId())) {
                throw err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_BRANCH_MIX", "Returns of different branches can't be on one replacement. Make one per branch.", "lines[" + i + "].returnLineId");
            }
            branchId = r.branchId();
            rows.add(new NewLine(i + 1, r.returnLineId(), r.itemId(), r.itemName(), qty));
        }
        UUID branch = branchId;
        BranchSummary usable = branches.usable(tenantId).stream().filter(b -> b.id().equals(branch)).findFirst()
                .orElseThrow(() -> err(HttpStatus.FORBIDDEN, "RETURNS_REPLACEMENT_BRANCH_FORBIDDEN", "You don't work at the branch of these returns.", "lines"));
        LocalDate today = LocalDate.now(clock);
        UUID fyId = years.on(branch, today).orElseThrow(() -> err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books.", null)).id();
        String docNo = numbers.next(branch, DOC_TYPE, fyId, null).number();
        UUID id;
        try {
            id = store.insert(new ReplacementStore.NewHeader(tenantId, branch, fyId, docNo, today, cmd.customerId(), notes, idempotencyKey, userId, clock.instant()), rows);
        } catch (DuplicateKeyException e) {
            Header earlier = idempotencyKey == null ? null : store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return replay(tenantId, earlier, cmd);
        }
        Detail d = detail(tenantId, store.find(tenantId, id, false).orElseThrow());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.REPLACEMENT, id, "Replacement " + docNo + " for " + d.customerName() + " at " + usable.name() + ", " + rows.size() + " lines")
                .after(Map.of("docNo", docNo, "customer", d.customerName(), "lines", rows.size(), "qtyDue", d.qtyDue())));
        return new Created(d, false);
    }

    private Created replay(UUID tenantId, Header earlier, NewReplacement cmd) {
        List<Line> lines = store.lines(tenantId, earlier.id());
        if (!earlier.customerId().equals(cmd.customerId()) || cmd.lines() == null || lines.size() != cmd.lines().size()) {
            throw err(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH", "This request was already used for a different replacement.", null);
        }
        return new Created(detail(tenantId, earlier), true);
    }

    private Header locked(UUID tenantId, UUID id, String ifMatch) {
        Header h = store.find(tenantId, id, true).orElseThrow(ReplacementService::notFound);
        if (Versions.fromIfMatch(ifMatch) != h.version()) {
            throw err(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.", null);
        }
        if (!"OPEN".equals(h.status())) {
            throw err(HttpStatus.CONFLICT, "RETURNS_REPLACEMENT_NOT_OPEN", "Only an open replacement can be changed.", null);
        }
        return h;
    }

    /** Records the posted invoice the replacement goods went out on and what was supplied from it, line by line. */
    @Transactional
    public Detail supply(UUID id, UUID invoiceId, List<SupplyLine> supplied, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header h = locked(tenantId, id, ifMatch);
        if (invoiceId == null) {
            throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_INVOICE_REQUIRED", "Choose the invoice the goods went out on.", "invoiceId");
        }
        if (supplied == null || supplied.isEmpty()) {
            throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_LINES_REQUIRED", "Enter the quantity supplied for at least one line.", "lines");
        }
        Map<UUID, Line> lines = store.lines(tenantId, id).stream().collect(Collectors.toMap(Line::id, Function.identity()));
        store.lockInvoice(tenantId, invoiceId);
        Map<UUID, Capacity> cap = store.capacity(tenantId, h.customerId(), invoiceId, lines.values().stream().map(Line::itemId).distinct().toList()).stream()
                .collect(Collectors.toMap(Capacity::itemId, Function.identity()));
        if (cap.isEmpty()) {
            // Not a posted invoice of this customer, or none of its replacement lines is an item of this replacement.
            throw err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_INVOICE_INVALID", "This must be a posted invoice of the same customer with replacement lines.", "invoiceId");
        }
        Map<UUID, BigDecimal> usedNow = new java.util.HashMap<>();
        Set<UUID> seen = new HashSet<>();
        LocalDate today = LocalDate.now(clock);
        int count = 0;
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < supplied.size(); i++) {
            SupplyLine s = supplied.get(i);
            String path = "lines[" + i + "]";
            Line line = s == null || s.lineId() == null ? null : lines.get(s.lineId());
            if (line == null) {
                throw err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_LINE_NOT_FOUND", "This line is not on the replacement.", path + ".lineId");
            }
            if (!seen.add(line.id())) {
                throw err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_DUPLICATE_LINE", "This line is already listed. Change its quantity instead.", path + ".lineId");
            }
            BigDecimal qty = ReplacementRules.qty(s.qty());
            if (qty == null) {
                throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_QTY_INVALID", "Enter a quantity above 0 with up to 4 decimals.", path + ".qty");
            }
            BigDecimal left = line.qtyDue().subtract(line.qtyReplaced());
            if (qty.compareTo(left) > 0) {
                throw err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_QTY_EXCEEDS_DUE", "Only " + q(left) + " of " + line.itemName() + " is still to replace.", path + ".qty");
            }
            Capacity c = cap.get(line.itemId());
            BigDecimal free = c == null ? BigDecimal.ZERO : c.flagged().subtract(c.used()).subtract(usedNow.getOrDefault(line.itemId(), BigDecimal.ZERO));
            if (qty.compareTo(free) > 0) {
                throw err(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_REPLACEMENT_QTY_EXCEEDS_INVOICE", "That invoice has only " + q(free.max(BigDecimal.ZERO)) + " of " + line.itemName() + " marked as replacement still free.", path + ".qty");
            }
            usedNow.merge(line.itemId(), qty, BigDecimal::add);
            store.addSupply(tenantId, id, line.id(), invoiceId, qty, today, userId, clock.instant());
            total = total.add(qty);
            count++;
        }
        boolean done = store.fulfilIfDone(tenantId, id, userId, clock.instant());
        if (!done) {
            store.touch(tenantId, id, userId, clock.instant());
        }
        Detail after = detail(tenantId, store.find(tenantId, id, false).orElseThrow());
        String invoiceNo = after.supplies().stream().filter(x -> x.invoiceId().equals(invoiceId)).map(SupplyView::invoiceNo).findFirst().orElse("");
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.REPLACEMENT, id, "Recorded " + q(total) + " units supplied on invoice " + invoiceNo + " against replacement " + h.docNo() + (done ? "; fulfilled" : ""))
                .after(Map.of("status", after.status(), "replaced", after.qtyReplaced(), "lines", count)));
        return after;
    }

    @Transactional
    public Detail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = locked(tenantId, id, ifMatch);
        String reason = ReplacementRules.clean(reasonText);
        if (reason == null || reason.length() > ReplacementRules.REASON_MAX) {
            throw err(HttpStatus.BAD_REQUEST, "RETURNS_REPLACEMENT_REASON_INVALID", "Say why, in up to " + ReplacementRules.REASON_MAX + " characters.", "reason");
        }
        if (store.hasSupplies(tenantId, id)) {
            throw err(HttpStatus.CONFLICT, "RETURNS_REPLACEMENT_NOT_CANCELLABLE", "Goods have already been supplied against this replacement, so it can't be cancelled.", null);
        }
        store.cancel(tenantId, id, reason, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.REPLACEMENT, id, "Cancelled replacement " + h.docNo()).after(Map.of("status", "CANCELLED", "reason", reason)));
        return detail(tenantId, store.find(tenantId, id, false).orElseThrow());
    }
}

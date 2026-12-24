package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;
import com.setupsworks.marunthagam.modules.inventory.api.StockTransfers;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentStore;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentStore.Header;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentStore.OpenLine;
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
 * Chain indents (PUR-20). An outlet (branch) raises an indent for medicines it needs, by hand or from its min / max levels;
 * submits it; head office then puts the open lines of several indents on one supplier purchase order, sends them from a
 * warehouse branch by stock transfer, or declines a line with a reason. The indent's status follows its lines and each
 * outlet's indents are listed with their status. Needs purchase.indent.view / .manage (outlet) / .consolidate (head office);
 * an outlet works on its own branches only, head office sees every outlet. Rules (builder's, confidence C): a line is
 * handled once and only by one way; a transfer sends the quantity asked or less, never more; a draft can be changed,
 * a submitted indent can be cancelled until head office has handled a line.
 */
@Service
public class IndentService {

    public static final String VIEW = "purchase.indent.view";
    public static final String MANAGE = "purchase.indent.manage";
    public static final String CONSOLIDATE = "purchase.indent.consolidate";
    private static final String DOC_TYPE = "IND";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");
    static final List<String> STATUSES = List.of("DRAFT", "SUBMITTED", "PARTIAL", "FULFILLED", "CLOSED", "CANCELLED");

    @Schema(name = "IndentSummary")
    public record Summary(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, LocalDate neededBy,
            String source, String status, long lines, long handledLines) {
    }

    @Schema(name = "IndentPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "IndentDocRef")
    public record DocRef(UUID id, String docNo, String status) {
    }

    @Schema(name = "IndentLine")
    public record LineView(UUID id, int lineNo, UUID itemId, String itemName, String itemCode, String qty, String fulfilment,
            String qtyFulfilled, DocRef purchaseOrder, DocRef stockTransfer, String declinedReason) {
    }

    @Schema(name = "IndentDetail")
    public record Detail(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, LocalDate neededBy,
            String source, String status, String notes, Instant submittedAt, Instant cancelledAt, String cancelReason,
            long version, List<LineView> lines) {
    }

    @Schema(name = "IndentCreated")
    public record Created(Detail indent, boolean replayed) {
    }

    @Schema(name = "IndentNewLine")
    public record NewLine(UUID itemId, String qty) {
    }

    @Schema(name = "IndentNew")
    public record NewIndent(UUID branchId, LocalDate neededBy, String notes, String source, List<NewLine> lines) {
    }

    @Schema(name = "IndentBranchOption")
    public record BranchOption(UUID id, String name, String code, boolean headOffice) {
    }

    @Schema(name = "IndentOptions")
    public record Options(List<BranchOption> branches, List<BranchOption> warehouses, boolean canManage, boolean canConsolidate,
            int maxLines, int notesMaxLength, List<String> statuses) {
    }

    @Schema(name = "IndentSuggestion")
    public record Suggestion(UUID itemId, String itemName, String onHand, String minQty, String maxQty, String alreadyAsked,
            String qty) {
    }

    @Schema(name = "IndentSuggestions")
    public record Suggestions(UUID branchId, List<Suggestion> items, boolean cutShort) {
    }

    @Schema(name = "IndentOutletStatus")
    public record OutletStatus(UUID branchId, String branchName, Map<String, Long> byStatus, long total) {
    }

    @Schema(name = "IndentOutletBreakdown")
    public record OutletQty(UUID lineId, UUID indentId, String indentNo, UUID branchId, String branchName, LocalDate neededBy,
            String qty) {
    }

    @Schema(name = "IndentConsolidatedItem")
    public record ConsolidatedItem(UUID itemId, String itemName, String itemCode, String totalQty, String onHand,
            List<OutletQty> outlets) {
    }

    @Schema(name = "IndentConsolidation")
    public record Consolidation(UUID warehouseBranchId, List<ConsolidatedItem> items) {
    }

    @Schema(name = "IndentOrderLineRate")
    public record OrderRate(UUID itemId, String rate) {
    }

    @Schema(name = "IndentOrderRequest")
    public record OrderRequest(List<UUID> lineIds, UUID supplierId, UUID deliveryBranchId, LocalDate expectedDate,
            String notes, List<OrderRate> rates) {
    }

    @Schema(name = "IndentOrderResult")
    public record OrderResult(UUID purchaseOrderId, String purchaseOrderNo, int lines, List<UUID> indentIds) {
    }

    @Schema(name = "IndentSendLine")
    public record SendLine(UUID lineId, String qty) {
    }

    @Schema(name = "IndentSendRequest")
    public record SendRequest(UUID indentId, UUID fromBranchId, List<SendLine> lines, String notes) {
    }

    @Schema(name = "IndentSendResult")
    public record SendResult(UUID stockTransferId, String stockTransferNo, int lines) {
    }

    private final IndentStore store;
    private final PurchaseOrderService orders;
    private final StockTransfers transfers;
    private final ReorderFacts stock;
    private final CatalogFacade catalog;
    private final BranchAccess branchAccess;
    private final BranchDirectory branches;
    private final NumberSeriesFacade numbers;
    private final FinancialYearLookup years;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final IndentProperties properties;
    private final Clock clock;

    IndentService(IndentStore store, PurchaseOrderService orders, StockTransfers transfers, ReorderFacts stock,
            CatalogFacade catalog, BranchAccess branchAccess, BranchDirectory branches, NumberSeriesFacade numbers,
            FinancialYearLookup years, AuditRecorder audit, PermissionChecker permissions, IndentProperties properties,
            Clock clock) {
        this.store = store;
        this.orders = orders;
        this.transfers = transfers;
        this.stock = stock;
        this.catalog = catalog;
        this.branchAccess = branchAccess;
        this.branches = branches;
        this.numbers = numbers;
        this.years = years;
        this.audit = audit;
        this.permissions = permissions;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = usableIds(tenantId, all);
        List<BranchOption> mine = all.stream().filter(b -> usable.contains(b.id())).map(IndentService::option).toList();
        return new Options(mine, permissions.has(CONSOLIDATE) ? mine : List.of(), permissions.has(MANAGE),
                permissions.has(CONSOLIDATE), properties.maxLines(), 300, STATUSES);
    }

    @Transactional(readOnly = true)
    public Page list(String status, UUID branchId, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        if (st != null && !STATUSES.contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_STATUS_INVALID",
                    "Status must be one of " + String.join(", ", STATUSES) + ".");
        }
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        var filter = new IndentStore.Filter(st, branchId, visibleBranches(tenantId),
                search == null ? null : IndentStore.likePattern(search));
        long total = store.count(tenantId, filter);
        long offset = (long) page * size;
        List<Summary> rows = offset >= total ? List.of() : store.page(tenantId, filter, (int) offset, size).stream()
                .map(h -> new Summary(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.neededBy(), h.source(),
                        h.status(), h.lineCount(), h.handledCount())).toList();
        return new Page(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, visible(tenantId, find(tenantId, id, false)));
    }

    /** Indent status per outlet: how many of each status every outlet has. */
    @Transactional(readOnly = true)
    public List<OutletStatus> outletStatus() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, OutletStatus> out = new LinkedHashMap<>();
        for (var c : store.outletCounts(tenantId, visibleBranches(tenantId))) {
            OutletStatus o = out.computeIfAbsent(c.branchId(), k -> new OutletStatus(k, c.branchName(), new LinkedHashMap<>(), 0));
            o.byStatus().put(c.status(), c.indents());
        }
        return out.values().stream().map(o -> new OutletStatus(o.branchId(), o.branchName(), o.byStatus(),
                o.byStatus().values().stream().mapToLong(Long::longValue).sum())).toList();
    }

    /**
     * What an outlet would order from its min / max levels: medicines at or below their minimum, quantity up to the maximum
     * (else the reorder quantity), less what it has already asked for on open indents.
     */
    @Transactional(readOnly = true)
    public Suggestions suggestions(UUID branchId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID branch = usableBranch(tenantId, branchId);
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        Map<UUID, BigDecimal> asked = store.openQtyByItem(tenantId, branch);
        List<Suggestion> out = new ArrayList<>();
        boolean cut = false;
        for (var e : stock.stockAndLevels(tenantId, branch, today).entrySet()) {
            ReorderFacts.ItemStock s = e.getValue();
            if (s.minQty() == null || s.onHand().compareTo(s.minQty()) > 0) {
                continue;
            }
            BigDecimal want = s.maxQty() != null && s.maxQty().compareTo(s.onHand()) > 0 ? s.maxQty().subtract(s.onHand())
                    : s.reorderQty();
            if (want == null) {
                continue;
            }
            BigDecimal qty = want.subtract(asked.getOrDefault(e.getKey(), BigDecimal.ZERO));
            var item = catalog.findItem(e.getKey()).orElse(null);
            if (qty.signum() <= 0 || item == null || !item.active() || item.discontinued()) {
                continue;
            }
            if (out.size() >= properties.suggestionLimit()) {
                cut = true;
                break;
            }
            out.add(new Suggestion(e.getKey(), item.name(), s.onHand().stripTrailingZeros().toPlainString(),
                    s.minQty().stripTrailingZeros().toPlainString(),
                    s.maxQty() == null ? null : s.maxQty().stripTrailingZeros().toPlainString(),
                    asked.getOrDefault(e.getKey(), BigDecimal.ZERO).stripTrailingZeros().toPlainString(),
                    qty.setScale(0, java.math.RoundingMode.CEILING).toPlainString()));
        }
        out.sort(java.util.Comparator.comparing(Suggestion::itemName, String.CASE_INSENSITIVE_ORDER));
        return new Suggestions(branch, out, cut);
    }

    /** Head office's working list: every open line, grouped by medicine with its outlets and what the warehouse holds. */
    @Transactional(readOnly = true)
    public Consolidation consolidation(UUID warehouseBranchId) {
        permissions.require(CONSOLIDATE);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, ReorderFacts.ItemStock> held = warehouseBranchId == null ? Map.of()
                : stock.stockAndLevels(tenantId, usableBranch(tenantId, warehouseBranchId), LocalDate.now(clock.withZone(BUSINESS_ZONE)));
        Map<UUID, List<OpenLine>> byItem = new LinkedHashMap<>();
        for (OpenLine l : store.openLines(tenantId)) {
            byItem.computeIfAbsent(l.itemId(), k -> new ArrayList<>()).add(l);
        }
        List<ConsolidatedItem> items = new ArrayList<>();
        for (var e : byItem.entrySet()) {
            OpenLine first = e.getValue().get(0);
            BigDecimal total = e.getValue().stream().map(OpenLine::qty).reduce(BigDecimal.ZERO, BigDecimal::add);
            var hold = held.get(e.getKey());
            items.add(new ConsolidatedItem(e.getKey(), first.itemName(), first.itemCode(), plain(total),
                    warehouseBranchId == null ? null : plain(hold == null ? BigDecimal.ZERO : hold.onHand()),
                    e.getValue().stream().map(l -> new OutletQty(l.lineId(), l.indentId(), l.indentNo(), l.branchId(),
                            l.branchName(), l.neededBy(), plain(l.qty()))).toList()));
        }
        items.sort(java.util.Comparator.comparing(ConsolidatedItem::itemName, String.CASE_INSENSITIVE_ORDER));
        return new Consolidation(warehouseBranchId, items);
    }

    // ------------------------------------------------------------------ the outlet's writes

    @Transactional
    public Created create(NewIndent cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return new Created(detail(tenantId, earlier), true);
            }
        }
        UUID branch = usableBranch(tenantId, cmd.branchId());
        List<IndentStore.NewLine> lines = checkLines(cmd.lines());
        String source = source(cmd.source());
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        checkNeededBy(cmd.neededBy(), today);
        String notes = notes(cmd.notes());
        UUID fyId = years.forBranchOn(branch, today).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY,
                "PURCHASE_INDENT_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(branch, DOC_TYPE, fyId, null).number();
        UUID id = Uuids.v7();
        try {
            store.insert(new IndentStore.NewHeader(tenantId, id, branch, fyId, docNo, today, cmd.neededBy(), source, notes,
                    idempotencyKey, userId, clock.instant()), lines);
        } catch (DuplicateKeyException e) {
            Header earlier = idempotencyKey == null ? null : store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return new Created(detail(tenantId, earlier), true);
        }
        Detail d = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.INDENT, id, "Indent " + docNo + " for " + d.branchName())
                .after(snapshot(d)));
        return new Created(d, false);
    }

    /** Changes a draft: the date, notes and every line are replaced. */
    @Transactional
    public Detail update(UUID id, NewIndent cmd, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = ownBranch(tenantId, find(tenantId, id, true));
        checkVersion(h, ifMatch);
        requireStatus(h, "DRAFT", "Only a draft can be changed.");
        List<IndentStore.NewLine> lines = checkLines(cmd.lines());
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        checkNeededBy(cmd.neededBy(), today);
        Detail before = detail(tenantId, h);
        if (!store.replaceDraft(tenantId, id, h.version(), cmd.neededBy(), notes(cmd.notes()), source(cmd.source()), lines,
                TenantContext.userId().orElse(null), clock.instant())) {
            throw conflict();
        }
        Detail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.INDENT, id, "Changed indent " + h.docNo())
                .before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    @Transactional
    public Detail submit(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = ownBranch(tenantId, find(tenantId, id, true));
        checkVersion(h, ifMatch);
        requireStatus(h, "DRAFT", "Only a draft can be submitted.");
        if (h.lineCount() < 1) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_INDENT_NO_LINES",
                    "Add at least one medicine before submitting the indent.");
        }
        if (!store.submit(tenantId, id, h.version(), TenantContext.userId().orElse(null), clock.instant())) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.INDENT, id, "Submitted indent " + h.docNo() + " to head office"));
        return detail(tenantId, find(tenantId, id, false));
    }

    /** The outlet withdraws an indent head office has not started on. */
    @Transactional
    public Detail cancel(UUID id, String reason, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = ownBranch(tenantId, find(tenantId, id, true));
        checkVersion(h, ifMatch);
        if (!Set.of("DRAFT", "SUBMITTED").contains(h.status()) || h.handledCount() > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_INDENT_NOT_CANCELLABLE",
                    "Head office has already started on this indent, so it can't be cancelled.");
        }
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 200 || why.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_REASON_INVALID",
                    "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        if (!store.cancel(tenantId, id, h.version(), why, TenantContext.userId().orElse(null), clock.instant())) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.INDENT, id, "Cancelled indent " + h.docNo() + ": " + why));
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ head office

    /** Puts the chosen open lines, summed per medicine, on one supplier purchase order (a draft the buyer then issues). */
    @Transactional
    public OrderResult orderFromSupplier(OrderRequest cmd, UUID idempotencyKey) {
        permissions.require(CONSOLIDATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        List<OpenLine> lines = openLines(tenantId, cmd.lineIds());
        Map<UUID, BigDecimal> qtyByItem = new LinkedHashMap<>();
        lines.forEach(l -> qtyByItem.merge(l.itemId(), l.qty(), BigDecimal::add));
        Map<UUID, String> rates = new LinkedHashMap<>();
        if (cmd.rates() != null) {
            cmd.rates().forEach(r -> rates.put(r.itemId(), r.rate()));
        }
        List<PurchaseOrderService.NewLine> poLines = new ArrayList<>();
        for (var e : qtyByItem.entrySet()) {
            String rate = rates.get(e.getKey());
            if (rate == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_RATE_REQUIRED",
                        "Enter a rate for every medicine on the order.").setProperty("field", "rates");
            }
            poLines.add(new PurchaseOrderService.NewLine(e.getKey(), plain(e.getValue()), rate));
        }
        PurchaseOrderService.Created created = orders.create(new PurchaseOrderService.NewOrder(cmd.supplierId(),
                cmd.deliveryBranchId(), cmd.expectedDate(), cmd.notes(), poLines), idempotencyKey);
        var po = created.order();
        Instant now = clock.instant();
        Set<UUID> indents = new java.util.LinkedHashSet<>();
        for (OpenLine l : lines) {
            if (!store.handleLine(tenantId, l.lineId(), "PURCHASE", l.qty(), po.id(), null, null, userId, now)) {
                throw conflict();
            }
            indents.add(l.indentId());
        }
        for (UUID indent : indents) {
            store.refreshStatus(tenantId, indent, userId, now);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.INDENT, indent,
                    "Indent lines put on purchase order " + po.docNo()));
        }
        return new OrderResult(po.id(), po.docNo(), poLines.size(), List.copyOf(indents));
    }

    /** Sends lines of one indent from a warehouse branch by stock transfer (earliest expiry first). */
    @Transactional
    public SendResult sendFromWarehouse(SendRequest cmd) {
        permissions.require(CONSOLIDATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        UUID from = usableBranch(tenantId, cmd.fromBranchId());
        if (cmd.indentId() == null || cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_LINES_REQUIRED", "Choose the lines to send.")
                    .setProperty("field", "lines");
        }
        Header indent = find(tenantId, cmd.indentId(), true);
        if (!Set.of("SUBMITTED", "PARTIAL").contains(indent.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_INDENT_NOT_OPEN", "This indent isn't waiting for head office.");
        }
        if (indent.branchId().equals(from)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_INDENT_SAME_BRANCH",
                    "The outlet can't be supplied from itself. Choose another branch to send from.").setProperty("field", "fromBranchId");
        }
        Map<UUID, OpenLine> open = openLines(tenantId, cmd.lines().stream().map(SendLine::lineId).toList()).stream()
                .collect(Collectors.toMap(OpenLine::lineId, l -> l));
        List<StockTransfers.Request> requests = new ArrayList<>();
        Map<UUID, BigDecimal> sentQty = new LinkedHashMap<>();
        for (SendLine l : cmd.lines()) {
            OpenLine o = open.get(l.lineId());
            if (!o.indentId().equals(indent.id())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_INDENT_LINE_MISMATCH",
                        "Send the lines of one indent at a time.");
            }
            BigDecimal qty = l.qty() == null || l.qty().isBlank() ? o.qty() : qty(l.qty(), "lines");
            if (qty.compareTo(o.qty()) > 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_INDENT_QTY_ABOVE_ASKED",
                        "You can't send more than the outlet asked for.").setProperty("field", "lines");
            }
            requests.add(new StockTransfers.Request(o.itemId(), qty));
            sentQty.put(l.lineId(), qty);
        }
        var sent = transfers.dispatch(tenantId, from, indent.branchId(), indent.id(), requests,
                cmd.notes() == null || cmd.notes().isBlank() ? "For indent " + indent.docNo() : cmd.notes(), userId);
        Instant now = clock.instant();
        for (SendLine l : cmd.lines()) {
            if (!store.handleLine(tenantId, l.lineId(), "TRANSFER", sentQty.get(l.lineId()), null, sent.transferId(), null, userId, now)) {
                throw conflict();
            }
        }
        store.refreshStatus(tenantId, indent.id(), userId, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.INDENT, indent.id(),
                "Indent " + indent.docNo() + " lines sent by stock transfer " + sent.docNo()));
        return new SendResult(sent.transferId(), sent.docNo(), requests.size());
    }

    @Transactional
    public Detail decline(UUID lineId, String reason) {
        permissions.require(CONSOLIDATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        OpenLine l = openLines(tenantId, List.of(lineId)).get(0);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 200 || why.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_REASON_INVALID",
                    "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        Instant now = clock.instant();
        if (!store.handleLine(tenantId, lineId, "DECLINED", null, null, null, why, userId, now)) {
            throw conflict();
        }
        store.refreshStatus(tenantId, l.indentId(), userId, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.INDENT, l.indentId(),
                "Declined " + l.itemName() + " on indent " + l.indentNo() + ": " + why));
        return detail(tenantId, find(tenantId, l.indentId(), false));
    }

    // ------------------------------------------------------------------ helpers

    private List<OpenLine> openLines(UUID tenantId, Collection<UUID> ids) {
        if (ids == null || ids.isEmpty() || new HashSet<>(ids).size() != ids.size()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_LINES_REQUIRED", "Choose the lines to handle.")
                    .setProperty("field", "lineIds");
        }
        List<OpenLine> found = store.lockOpenLines(tenantId, ids);
        if (found.size() != ids.size()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_INDENT_LINE_NOT_OPEN",
                    "One of these lines was already handled or isn't waiting for head office. Reload and choose again.");
        }
        return found;
    }

    private List<IndentStore.NewLine> checkLines(List<NewLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_LINES_REQUIRED",
                    "Add at least one medicine to the indent.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_TOO_MANY_LINES",
                    "An indent can have at most " + properties.maxLines() + " medicines. Split it into two indents.")
                    .setProperty("field", "lines");
        }
        Set<UUID> seen = new HashSet<>();
        List<IndentStore.NewLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            BigDecimal qty = qty(l.qty(), "lines[" + i + "].qty");
            if (l.itemId() == null || !seen.add(l.itemId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_INDENT_DUPLICATE_ITEM",
                        "This medicine is already on the indent. Change its quantity instead.")
                        .setProperty("field", "lines[" + i + "].itemId");
            }
            var item = catalog.findItem(l.itemId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                    "PURCHASE_INDENT_ITEM_NOT_FOUND", "One of the medicines doesn't exist."));
            if (!item.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_INDENT_ITEM_INACTIVE",
                        item.name() + " is switched off, so it can't be ordered.");
            }
            if (item.discontinued()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_DISCONTINUED",
                        item.name() + " is discontinued, so it can't be ordered.");
            }
            out.add(new IndentStore.NewLine(l.itemId(), qty));
        }
        return out;
    }

    private static BigDecimal qty(String text, String field) {
        try {
            BigDecimal q = new BigDecimal(text == null ? "" : text.trim());
            if (q.signum() > 0 && q.compareTo(MAX_QTY) < 0 && q.scale() <= 3) {
                return q;
            }
        } catch (NumberFormatException ignored) {
            // falls through to the error
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_QTY_INVALID",
                "Enter a quantity above 0 and below 100000, with up to 3 decimals.").setProperty("field", field);
    }

    private static String source(String s) {
        String v = s == null || s.isBlank() ? "MANUAL" : s.trim().toUpperCase();
        if (!v.equals("MANUAL") && !v.equals("MIN_MAX")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_SOURCE_INVALID", "Source must be MANUAL or MIN_MAX.")
                    .setProperty("field", "source");
        }
        return v;
    }

    private static String notes(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.trim();
        if (t.length() > 300 || t.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_NOTES_INVALID", "Notes can be up to 300 characters.")
                    .setProperty("field", "notes");
        }
        return t;
    }

    private void checkNeededBy(LocalDate neededBy, LocalDate today) {
        if (neededBy != null && (neededBy.isBefore(today) || ChronoUnit.DAYS.between(today, neededBy) > properties.maxNeededByDays())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_NEEDED_BY_INVALID",
                    "Choose a date from today to " + properties.maxNeededByDays() + " days ahead.").setProperty("field", "neededBy");
        }
    }

    private Set<UUID> usableIds(UUID tenantId, List<BranchSummary> all) {
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all.stream().map(BranchSummary::id).toList());
    }

    /** null = every branch (head office); otherwise only the branches the person works at. */
    private Collection<UUID> visibleBranches(UUID tenantId) {
        if (permissions.has(CONSOLIDATE)) {
            return null;
        }
        return usableIds(tenantId, branches.branches(tenantId));
    }

    private Header visible(UUID tenantId, Header h) {
        Collection<UUID> only = visibleBranches(tenantId);
        if (only != null && !only.contains(h.branchId())) {
            throw notFound();
        }
        return h;
    }

    /** An outlet's indent can be changed only by people who work there; anyone else gets the same 404 as for a missing one. */
    private Header ownBranch(UUID tenantId, Header h) {
        if (!usableIds(tenantId, branches.branches(tenantId)).contains(h.branchId())) {
            throw notFound();
        }
        return h;
    }

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = usableIds(tenantId, all);
        if (wanted != null) {
            if (!usable.contains(wanted)) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_BRANCH_INVALID",
                        "Choose one of the branches you work at.").setProperty("field", "branchId");
            }
            return wanted;
        }
        if (usable.size() == 1) {
            return usable.iterator().next();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_INDENT_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INDENT_BRANCH_REQUIRED", "Choose the outlet this indent is for.")
                .setProperty("field", "branchId");
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(IndentService::notFound);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_INDENT_NOT_FOUND", "This indent doesn't exist.");
    }

    private static void requireStatus(Header h, String status, String message) {
        if (!status.equals(h.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_INDENT_NOT_" + status,
                    message + " This one is " + h.status().toLowerCase() + ".");
        }
    }

    private static void checkVersion(Header h, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != h.version()) {
            throw conflict();
        }
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static BranchOption option(BranchSummary b) {
        return new BranchOption(b.id(), b.name(), b.code(), b.headOffice());
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private Detail detail(UUID tenantId, Header h) {
        List<IndentStore.Line> lines = store.lines(tenantId, h.id());
        Map<UUID, IndentStore.DocRef> pos = store.orders(tenantId, lines.stream().map(IndentStore.Line::purchaseOrderId)
                .filter(java.util.Objects::nonNull).distinct().toList()).stream().collect(Collectors.toMap(IndentStore.DocRef::id, r -> r));
        Map<UUID, StockTransfers.Brief> trs = transfers.briefs(tenantId, lines.stream().map(IndentStore.Line::stockTransferId)
                .filter(java.util.Objects::nonNull).distinct().toList()).stream().collect(Collectors.toMap(StockTransfers.Brief::id, b -> b));
        List<LineView> views = lines.stream().map(l -> new LineView(l.id(), l.lineNo(), l.itemId(), l.itemName(), l.itemCode(),
                plain(l.qty()), l.fulfilment(), l.qtyFulfilled() == null ? null : plain(l.qtyFulfilled()),
                l.purchaseOrderId() == null || !pos.containsKey(l.purchaseOrderId()) ? null
                        : new DocRef(l.purchaseOrderId(), pos.get(l.purchaseOrderId()).docNo(), pos.get(l.purchaseOrderId()).status()),
                l.stockTransferId() == null || !trs.containsKey(l.stockTransferId()) ? null
                        : new DocRef(l.stockTransferId(), trs.get(l.stockTransferId()).docNo(), trs.get(l.stockTransferId()).status()),
                l.declinedReason())).toList();
        return new Detail(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.neededBy(), h.source(), h.status(),
                h.notes(), h.submittedAt(), h.cancelledAt(), h.cancelReason(), h.version(), views);
    }

    private static Map<String, Object> snapshot(Detail d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("branch", d.branchName());
        m.put("status", d.status());
        m.put("neededBy", d.neededBy() == null ? null : d.neededBy().toString());
        m.put("lines", d.lines().stream().map(l -> l.itemName() + " x " + l.qty()).toList());
        return m;
    }
}

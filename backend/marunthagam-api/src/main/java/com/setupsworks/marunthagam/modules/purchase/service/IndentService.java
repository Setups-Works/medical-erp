package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;
import com.setupsworks.marunthagam.modules.inventory.api.StockTransfers;
import com.setupsworks.marunthagam.modules.purchase.domain.Indent;
import com.setupsworks.marunthagam.modules.purchase.domain.IndentLine.Content;
import com.setupsworks.marunthagam.modules.purchase.domain.IndentLine;
import com.setupsworks.marunthagam.modules.purchase.domain.IndentStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;
import com.setupsworks.marunthagam.modules.purchase.dto.request.IndentFilter;
import com.setupsworks.marunthagam.modules.purchase.dto.request.IndentLineRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.IndentOrderRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.IndentReasonRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.IndentRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.IndentSendLineRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.IndentSendRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderCreateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderLineRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentBranchOptionResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentConsolidatedItemResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentConsolidationResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentDocRefResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentOptionsResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentOrderResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentOutletStatusResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentPageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentSendResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentSuggestionResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.IndentSuggestionsResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.IndentMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentLineRepository.ItemQty;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentLineRepository.LineCounts;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentLineRepository.OpenLine;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentRepository.OutletCount;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.IndentSpecifications;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseBranchRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseItemRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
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

    private static final String MANAGE = "purchase.indent.manage";
    private static final String CONSOLIDATE = "purchase.indent.consolidate";
    private static final String DOC_TYPE = "IND";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");
    private static final int NOTES_MAX = 300;
    private static final int REASON_MAX = 200;
    private static final List<String> STATUSES = Arrays.stream(IndentStatus.values()).map(Enum::name).toList();
    /** Ties by creation then id (UUIDv7, time-ordered) so pages never overlap. */
    private static final Sort NEWEST = Sort.by(Sort.Order.desc("docDate"), Sort.Order.desc("createdAt"),
            Sort.Order.desc("id"));

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(IndentDetailResponse indent, boolean replayed) {
    }

    private final IndentRepository indents;
    private final IndentLineRepository lineRows;
    private final PurchaseOrderRepository orderRows;
    private final PurchaseItemRepository itemRows;
    private final PurchaseBranchRepository branchRows;
    private final IndentMapper mapper;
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

    IndentService(IndentRepository indents, IndentLineRepository lineRows, PurchaseOrderRepository orderRows,
            PurchaseItemRepository itemRows, PurchaseBranchRepository branchRows, IndentMapper mapper,
            PurchaseOrderService orders, StockTransfers transfers, ReorderFacts stock, CatalogFacade catalog, BranchAccess branchAccess, BranchDirectory branches, NumberSeriesFacade numbers,
            FinancialYearLookup years, AuditRecorder audit, PermissionChecker permissions, IndentProperties properties,
            Clock clock) {
        this.indents = indents;
        this.lineRows = lineRows;
        this.orderRows = orderRows;
        this.itemRows = itemRows;
        this.branchRows = branchRows;
        this.mapper = mapper;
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
    public IndentOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = usableIds(tenantId, all);
        List<IndentBranchOptionResponse> mine = all.stream().filter(b -> usable.contains(b.id())).map(mapper::toBranch).toList();
        return new IndentOptionsResponse(mine, permissions.has(CONSOLIDATE) ? mine : List.of(), permissions.has(MANAGE),
                permissions.has(CONSOLIDATE), properties.maxLines(), NOTES_MAX, STATUSES);
    }

    @Transactional(readOnly = true)
    public IndentPageResponse list(IndentFilter f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String typed = f.status() == null || f.status().isBlank() ? null : f.status().trim().toUpperCase(Locale.ROOT);
        if (typed != null && !STATUSES.contains(typed)) {
            throw PurchaseErrors.invalid("PURCHASE_INDENT_STATUS_INVALID",
                    "Status must be one of " + String.join(", ", STATUSES) + ".");
        }
        String search = f.q() == null || f.q().isBlank() ? null : f.q().trim().replaceAll("\\s+", " ");
        Page<Indent> found = indents.findAll(IndentSpecifications.matching(tenantId,
                typed == null ? null : IndentStatus.valueOf(typed), f.branchId(), visibleBranches(tenantId),
                search == null ? null : SearchText.contains(search)), Paging.at(page, size).withSort(NEWEST));
        Map<UUID, LineCounts> counts = lineRows.countLines(tenantId, found.map(Indent::getId).getContent()).stream()
                .collect(Collectors.toMap(LineCounts::getIndentId, c -> c));
        return new IndentPageResponse(found.map(i -> {
            LineCounts c = counts.get(i.getId());
            return mapper.toSummary(i, c == null ? 0 : c.getTotal(), c == null ? 0 : c.getHandled());
        }).getContent(), page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public IndentDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, visible(tenantId,
                indents.findByTenantIdAndId(tenantId, id).orElseThrow(IndentService::notFound)));
    }

    /** Indent status per outlet: how many of each status every outlet has. */
    @Transactional(readOnly = true)
    public List<IndentOutletStatusResponse> outletStatus() {
        UUID tenantId = TenantContext.requireTenantId();
        Collection<UUID> only = visibleBranches(tenantId);
        Map<UUID, List<OutletCount>> byOutlet = indents.countByOutlet(tenantId).stream()
                .filter(c -> only == null || only.contains(c.getBranchId()))
                .collect(Collectors.groupingBy(OutletCount::getBranchId, LinkedHashMap::new, Collectors.toList()));
        return byOutlet.values().stream().map(mapper::toOutletStatus).toList();
    }

    /**
     * What an outlet would order from its min / max levels: medicines at or below their minimum, quantity up to the maximum
     * (else the reorder quantity), less what it has already asked for on open indents.
     */
    @Transactional(readOnly = true)
    public IndentSuggestionsResponse suggestions(UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID branch = usableBranch(tenantId, branchId);
        Map<UUID, BigDecimal> asked = lineRows.sumAsked(tenantId, branch).stream()
                .collect(Collectors.toMap(ItemQty::getItemId, ItemQty::getQty));
        List<IndentSuggestionResponse> out = new ArrayList<>();
        boolean cut = false;
        for (var e : stock.stockAndLevels(tenantId, branch, today()).entrySet()) {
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
            out.add(mapper.toSuggestion(e.getKey(), item.name(), s, asked.getOrDefault(e.getKey(), BigDecimal.ZERO),
                    qty.setScale(0, RoundingMode.CEILING)));
        }
        out.sort(Comparator.comparing(IndentSuggestionResponse::itemName, String.CASE_INSENSITIVE_ORDER));
        return new IndentSuggestionsResponse(branch, out, cut);
    }

    /** Head office's working list: every open line, grouped by medicine with its outlets and what the warehouse holds. */
    @Transactional(readOnly = true)
    public IndentConsolidationResponse consolidation(UUID warehouseBranchId) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, ReorderFacts.ItemStock> held = warehouseBranchId == null ? Map.of()
                : stock.stockAndLevels(tenantId, usableBranch(tenantId, warehouseBranchId), today());
        Map<UUID, List<OpenLine>> byItem = new LinkedHashMap<>();
        for (OpenLine l : lineRows.findOpen(tenantId)) {
            byItem.computeIfAbsent(l.getItemId(), k -> new ArrayList<>()).add(l);
        }
        List<IndentConsolidatedItemResponse> items = new ArrayList<>();
        for (var e : byItem.entrySet()) {
            BigDecimal total = e.getValue().stream().map(OpenLine::getQty).reduce(BigDecimal.ZERO, BigDecimal::add);
            var hold = held.get(e.getKey());
            BigDecimal onHand = hold == null ? BigDecimal.ZERO : hold.onHand();
            items.add(mapper.toConsolidatedItem(e.getValue().getFirst(), total,
                    warehouseBranchId == null ? null : onHand, e.getValue()));
        }
        items.sort(Comparator.comparing(IndentConsolidatedItemResponse::itemName, String.CASE_INSENSITIVE_ORDER));
        return new IndentConsolidationResponse(warehouseBranchId, items);
    }

    // ------------------------------------------------------------------ the outlet's writes

    @Transactional
    public Created create(IndentRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            indents.lock("indent:" + tenantId + ":" + idempotencyKey);
            Indent earlier = indents.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return new Created(detail(tenantId, earlier), true);
            }
        }
        UUID branch = usableBranch(tenantId, cmd.branchId());
        List<Content> lines = checkLines(cmd.lines());
        LocalDate today = today();
        Indent.Content content = content(cmd, today);
        UUID fyId = years.forBranchOn(branch, today).orElseThrow(() -> PurchaseErrors.refused(
                "PURCHASE_INDENT_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(branch, DOC_TYPE, fyId, null).number();
        Indent indent = indents.saveAndFlush(new Indent(tenantId,
                branchRows.findByTenantIdAndId(tenantId, branch).orElseThrow(), new Indent.Numbers(fyId, docNo, today),
                content, idempotencyKey, userId, clock.instant()));
        saveLines(indent, lines, userId);
        IndentDetailResponse d = detail(tenantId, indent);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.INDENT, indent.getId(),
                "Indent " + docNo + " for " + d.branchName()).after(snapshot(d)));
        return new Created(d, false);
    }

    /** Changes a draft: the date, notes and every line are replaced. */
    @Transactional
    public IndentDetailResponse update(UUID id, IndentRequest cmd, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Indent indent = ownBranch(tenantId, forUpdate(tenantId, id));
        checkVersion(indent, version);
        requireDraft(indent, "Only a draft can be changed.");
        List<Content> lines = checkLines(cmd.lines());
        Indent.Content content = content(cmd, today());
        IndentDetailResponse before = detail(tenantId, indent);
        indent.change(content, userId, clock.instant());
        lineRows.deleteLines(tenantId, id);
        saveLines(indent, lines, userId);
        IndentDetailResponse after = detail(tenantId, indent);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.INDENT, id, "Changed indent " + indent.getDocNo())
                .before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    @Transactional
    public IndentDetailResponse submit(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Indent indent = ownBranch(tenantId, forUpdate(tenantId, id));
        checkVersion(indent, version);
        requireDraft(indent, "Only a draft can be submitted.");
        if (lineRows.countLines(tenantId, List.of(id)).isEmpty()) {
            throw PurchaseErrors.refused("PURCHASE_INDENT_NO_LINES",
                    "Add at least one medicine before submitting the indent.");
        }
        indent.submit(TenantContext.userId().orElse(null), clock.instant());
        indents.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.INDENT, id,
                "Submitted indent " + indent.getDocNo() + " to head office"));
        return detail(tenantId, indent);
    }

    /** The outlet withdraws an indent head office has not started on. */
    @Transactional
    public IndentDetailResponse cancel(UUID id, IndentReasonRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Indent indent = ownBranch(tenantId, forUpdate(tenantId, id));
        checkVersion(indent, version);
        boolean started = lineRows.countLines(tenantId, List.of(id)).stream().anyMatch(c -> c.getHandled() > 0);
        if (started || indent.getStatus() != IndentStatus.DRAFT && indent.getStatus() != IndentStatus.SUBMITTED) {
            throw PurchaseErrors.conflict("PURCHASE_INDENT_NOT_CANCELLABLE",
                    "Head office has already started on this indent, so it can't be cancelled.");
        }
        String why = reason(request.reason());
        indent.cancel(why, TenantContext.userId().orElse(null), clock.instant());
        indents.flush();
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.INDENT, id,
                "Cancelled indent " + indent.getDocNo() + ": " + why));
        return detail(tenantId, indent);
    }

    // ------------------------------------------------------------------ head office

    /** Puts the chosen open lines, summed per medicine, on one supplier purchase order (a draft the buyer then issues). */
    @Transactional
    public IndentOrderResponse orderFromSupplier(IndentOrderRequest cmd, UUID idempotencyKey) {
        permissions.require("purchase.order.manage"); // besides the permission to consolidate: this makes an order
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        List<OpenLine> lines = openLines(tenantId, cmd.lineIds());
        Map<UUID, BigDecimal> qtyByItem = new LinkedHashMap<>();
        lines.forEach(l -> qtyByItem.merge(l.getItemId(), l.getQty(), BigDecimal::add));
        Map<UUID, String> rates = new HashMap<>();
        if (cmd.rates() != null) {
            cmd.rates().forEach(r -> rates.put(r.itemId(), r.rate()));
        }
        List<PurchaseOrderLineRequest> ordered = new ArrayList<>();
        for (var e : qtyByItem.entrySet()) {
            String rate = rates.get(e.getKey());
            if (rate == null) {
                throw PurchaseErrors.invalid("PURCHASE_INDENT_RATE_REQUIRED",
                        "Enter a rate for every medicine on the order.", "rates");
            }
            ordered.add(new PurchaseOrderLineRequest(e.getKey(), e.getValue().stripTrailingZeros().toPlainString(), rate));
        }
        var po = orders.create(new PurchaseOrderCreateRequest(cmd.supplierId(), cmd.deliveryBranchId(),
                cmd.expectedDate(), cmd.notes(), ordered), idempotencyKey).order();
        Instant now = clock.instant();
        rows(tenantId, lines).values().forEach(l -> l.order(po.id(), userId, now));
        Set<UUID> handled = new LinkedHashSet<>();
        lines.forEach(l -> handled.add(l.getIndentId()));
        for (UUID indent : handled) {
            followLines(tenantId, indent, userId, now);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.INDENT, indent,
                    "Indent lines put on purchase order " + po.docNo()));
        }
        return new IndentOrderResponse(po.id(), po.docNo(), ordered.size(), List.copyOf(handled));
    }

    /** Sends lines of one indent from a warehouse branch by stock transfer (earliest expiry first). */
    @Transactional
    public IndentSendResponse sendFromWarehouse(IndentSendRequest cmd) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        UUID from = usableBranch(tenantId, cmd.fromBranchId());
        if (cmd.indentId() == null || cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_INDENT_LINES_REQUIRED", "Choose the lines to send.")
                    .setProperty("field", "lines");
        }
        Indent indent = forUpdate(tenantId, cmd.indentId());
        if (!indent.getStatus().isOpen()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_INDENT_NOT_OPEN", "This indent isn't waiting for head office.");
        }
        if (indent.getBranch().getId().equals(from)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_INDENT_SAME_BRANCH",
                    "The outlet can't be supplied from itself. Choose another branch to send from.").setProperty("field", "fromBranchId");
        }
        Map<UUID, OpenLine> open = openLines(tenantId, cmd.lines().stream().map(IndentSendLineRequest::lineId).toList()).stream()
                .collect(Collectors.toMap(OpenLine::getLineId, l -> l));
        List<StockTransfers.Request> requests = new ArrayList<>();
        Map<UUID, BigDecimal> sentQty = new LinkedHashMap<>();
        for (IndentSendLineRequest l : cmd.lines()) {
            OpenLine o = open.get(l.lineId());
            if (!o.getIndentId().equals(indent.getId())) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_INDENT_LINE_MISMATCH",
                        "Send the lines of one indent at a time.");
            }
            BigDecimal qty = l.qty() == null || l.qty().isBlank() ? o.getQty() : qty(l.qty(), "lines");
            if (qty.compareTo(o.getQty()) > 0) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_INDENT_QTY_ABOVE_ASKED",
                        "You can't send more than the outlet asked for.").setProperty("field", "lines");
            }
            requests.add(new StockTransfers.Request(o.getItemId(), qty));
            sentQty.put(l.lineId(), qty);
        }
        var sent = transfers.dispatch(tenantId, from, indent.getBranch().getId(), indent.getId(), requests,
                cmd.notes() == null || cmd.notes().isBlank() ? "For indent " + indent.getDocNo() : cmd.notes(), userId);
        Instant now = clock.instant();
        Map<UUID, IndentLine> rows = rows(tenantId, open.values());
        sentQty.forEach((line, qty) -> rows.get(line).send(qty, sent.transferId(), userId, now));
        followLines(tenantId, indent.getId(), userId, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.INDENT, indent.getId(),
                "Indent " + indent.getDocNo() + " lines sent by stock transfer " + sent.docNo()));
        return new IndentSendResponse(sent.transferId(), sent.docNo(), requests.size());
    }

    @Transactional
    public IndentDetailResponse decline(UUID lineId, IndentReasonRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        List<OpenLine> open = openLines(tenantId, List.of(lineId));
        OpenLine line = open.getFirst();
        String why = reason(request.reason());
        Instant now = clock.instant();
        rows(tenantId, open).get(lineId).decline(why, userId, now);
        Indent indent = followLines(tenantId, line.getIndentId(), userId, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.INDENT, line.getIndentId(),
                "Declined " + line.getItemName() + " on indent " + line.getIndentNo() + ": " + why));
        return detail(tenantId, indent);
    }

    // ------------------------------------------------------------------ helpers

    private List<OpenLine> openLines(UUID tenantId, Collection<UUID> ids) {
        if (ids == null || ids.isEmpty() || new HashSet<>(ids).size() != ids.size()) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_INDENT_LINES_REQUIRED", "Choose the lines to handle.")
                    .setProperty("field", "lineIds");
        }
        List<OpenLine> found = lineRows.lockOpen(tenantId, ids);
        if (found.size() != ids.size()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_INDENT_LINE_NOT_OPEN",
                    "One of these lines was already handled or isn't waiting for head office. Reload and choose again.");
        }
        return found;
    }

    private List<Content> checkLines(List<IndentLineRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_INDENT_LINES_REQUIRED",
                    "Add at least one medicine to the indent.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_INDENT_TOO_MANY_LINES",
                    "An indent can have at most " + properties.maxLines() + " medicines. Split it into two indents.")
                    .setProperty("field", "lines");
        }
        Set<UUID> seen = new HashSet<>();
        List<Content> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            IndentLineRequest l = lines.get(i);
            BigDecimal qty = qty(l.qty(), "lines[" + i + "].qty");
            if (l.itemId() == null || !seen.add(l.itemId())) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_INDENT_DUPLICATE_ITEM",
                        "This medicine is already on the indent. Change its quantity instead.")
                        .setProperty("field", "lines[" + i + "].itemId");
            }
            var item = catalog.findItem(l.itemId()).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                    "PURCHASE_INDENT_ITEM_NOT_FOUND", "One of the medicines doesn't exist."));
            if (!item.active()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_INDENT_ITEM_INACTIVE",
                        item.name() + " is switched off, so it can't be ordered.");
            }
            if (item.discontinued()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "CATALOG_ITEM_DISCONTINUED",
                        item.name() + " is discontinued, so it can't be ordered.");
            }
            out.add(new Content(l.itemId(), qty));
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
        throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_INDENT_QTY_INVALID",
                "Enter a quantity above 0 and below 100000, with up to 3 decimals.").setProperty("field", field);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    /** What was typed besides the lines, checked. */
    private Indent.Content content(IndentRequest cmd, LocalDate today) {
        String source = cmd.source() == null || cmd.source().isBlank() ? "MANUAL"
                : cmd.source().trim().toUpperCase(Locale.ROOT);
        if (!source.equals("MANUAL") && !source.equals("MIN_MAX")) {
            throw PurchaseErrors.invalid("PURCHASE_INDENT_SOURCE_INVALID", "Source must be MANUAL or MIN_MAX.", "source");
        }
        LocalDate neededBy = cmd.neededBy();
        if (neededBy != null && (neededBy.isBefore(today)
                || ChronoUnit.DAYS.between(today, neededBy) > properties.maxNeededByDays())) {
            throw PurchaseErrors.invalid("PURCHASE_INDENT_NEEDED_BY_INVALID",
                    "Choose a date from today to " + properties.maxNeededByDays() + " days ahead.", "neededBy");
        }
        String notes = cmd.notes() == null || cmd.notes().isBlank() ? null : cmd.notes().trim();
        if (notes != null && (notes.length() > NOTES_MAX || CONTROL.matcher(notes).find())) {
            throw PurchaseErrors.invalid("PURCHASE_INDENT_NOTES_INVALID",
                    "Notes can be up to " + NOTES_MAX + " characters.", "notes");
        }
        return new Indent.Content(neededBy, source, notes);
    }

    private static String reason(String text) {
        String why = text == null ? "" : text.trim();
        if (why.length() < 3 || why.length() > REASON_MAX || CONTROL.matcher(why).find()) {
            throw PurchaseErrors.invalid("PURCHASE_INDENT_REASON_INVALID",
                    "Give a reason of 3 to " + REASON_MAX + " characters.", "reason");
        }
        return why;
    }

    /** Numbered from 1 in the order typed. */
    private void saveLines(Indent indent, List<Content> lines, UUID userId) {
        UUID tenantId = indent.getTenantId();
        Map<UUID, PurchaseItem> items = itemRows.findByTenantIdAndIdIn(tenantId,
                lines.stream().map(Content::itemId).toList()).stream().collect(Collectors.toMap(PurchaseItem::getId, i -> i));
        List<IndentLine> rows = new ArrayList<>();
        for (Content l : lines) {
            rows.add(new IndentLine(tenantId, indent.getId(), rows.size() + 1, items.get(l.itemId()), l.qty(), userId,
                    clock.instant()));
        }
        lineRows.saveAllAndFlush(rows);
    }

    /** The rows of these lines, which the caller has locked. */
    private Map<UUID, IndentLine> rows(UUID tenantId, Collection<OpenLine> lines) {
        return lineRows.findByTenantIdAndIdIn(tenantId, lines.stream().map(OpenLine::getLineId).toList()).stream()
                .collect(Collectors.toMap(IndentLine::getId, l -> l));
    }

    /** SUBMITTED, PARTIAL, FULFILLED or CLOSED, as the lines now are. */
    private Indent followLines(UUID tenantId, UUID id, UUID userId, Instant now) {
        lineRows.flush();
        Indent indent = forUpdate(tenantId, id);
        LineCounts c = lineRows.countLines(tenantId, List.of(id)).getFirst();
        indent.follow(IndentStatus.of(c.getTotal(), c.getHandled(), c.getServed()), userId, now);
        indents.flush();
        return indent;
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

    private Indent visible(UUID tenantId, Indent h) {
        Collection<UUID> only = visibleBranches(tenantId);
        if (only != null && !only.contains(h.getBranch().getId())) {
            throw notFound();
        }
        return h;
    }

    /** An outlet's indent can be changed only by people who work there; anyone else gets the same 404 as for a missing one. */
    private Indent ownBranch(UUID tenantId, Indent h) {
        if (!usableIds(tenantId, branches.branches(tenantId)).contains(h.getBranch().getId())) {
            throw notFound();
        }
        return h;
    }

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = usableIds(tenantId, all);
        if (wanted != null) {
            if (!usable.contains(wanted)) {
                throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_INDENT_BRANCH_INVALID",
                        "Choose one of the branches you work at.").setProperty("field", "branchId");
            }
            return wanted;
        }
        if (usable.size() == 1) {
            return usable.iterator().next();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_INDENT_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_INDENT_BRANCH_REQUIRED", "Choose the outlet this indent is for.")
                .setProperty("field", "branchId");
    }

    private Indent forUpdate(UUID tenantId, UUID id) {
        return indents.findForUpdate(tenantId, id).orElseThrow(IndentService::notFound);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PURCHASE_INDENT_NOT_FOUND", "This indent doesn't exist.");
    }

    private static void requireDraft(Indent h, String message) {
        if (h.getStatus() != IndentStatus.DRAFT) {
            throw PurchaseErrors.conflict("PURCHASE_INDENT_NOT_DRAFT",
                    message + " This one is " + h.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
    }

    private static void checkVersion(Indent h, long version) {
        if (version != h.getVersion()) {
            throw PurchaseErrors.changedMeanwhile();
        }
    }

    private IndentDetailResponse detail(UUID tenantId, Indent indent) {
        List<IndentLine> lines = lineRows.findByTenantIdAndIndentIdOrderByLineNo(tenantId, indent.getId());
        List<UUID> orderIds = lines.stream().map(IndentLine::getPurchaseOrderId).filter(Objects::nonNull).distinct().toList();
        List<UUID> transferIds = lines.stream().map(IndentLine::getStockTransferId).filter(Objects::nonNull).distinct().toList();
        Map<UUID, IndentDocRefResponse> documents = new HashMap<>();
        orderRows.findByTenantIdAndIdIn(tenantId, orderIds).forEach(o -> documents.put(o.getId(), mapper.toDocRef(o)));
        transfers.briefs(tenantId, transferIds).forEach(t -> documents.put(t.id(), mapper.toDocRef(t)));
        return mapper.toDetail(indent, lines.stream().map(l -> mapper.toLine(l, documents.get(l.getPurchaseOrderId()),
                documents.get(l.getStockTransferId()))).toList());
    }

    private static Map<String, Object> snapshot(IndentDetailResponse d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("branch", d.branchName());
        m.put("status", d.status());
        m.put("neededBy", d.neededBy() == null ? null : d.neededBy().toString());
        m.put("lines", d.lines().stream().map(l -> l.itemName() + " x " + l.qty()).toList());
        return m;
    }
}

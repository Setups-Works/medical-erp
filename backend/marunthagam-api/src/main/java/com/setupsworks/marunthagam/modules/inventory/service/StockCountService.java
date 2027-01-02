package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.domain.StockCount;
import com.setupsworks.marunthagam.modules.inventory.domain.StockCountLine;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockCountEntryRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockCountRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountOptionsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockCountSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.StockCountMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.StockCountLineRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockCountQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockCountQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockCountRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Posting;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Physical stock count / cycle count (INV-09). A count snapshots what the system holds of each batch of a branch (the whole
 * branch, or only chosen medicines for a cycle count); people enter what is on the shelf; posting writes each difference as one
 * COUNT row in the ledger. The difference is counted minus the snapshot and is applied to the balance as it is when posted, so
 * sales made while counting stay valid; a balance that would go below zero refuses the post (409). Lines left empty are not
 * adjusted. Counting needs inventory.count.manage, posting inventory.count.post (a manager's step), both at a branch the person
 * works at. A posted count is never edited. Rules (builder's, confidence C): one batch per line, whole branch counts only batches
 * that hold stock, a batch found on the shelf that the system doesn't know is added by a stock voucher, not here.
 */
@Service
public class StockCountService {

    public static final String POST = "inventory.count.post";
    private static final String DOC_TYPE = "SC";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");

    /** What was started, and whether an earlier request with the same key had started it. */
    public record Created(StockCountDetailResponse count, boolean replayed) {
    }

    private final StockCountRepository counts;
    private final StockCountLineRepository countLines;
    private final StockCountQueries store;
    private final StockLedger ledger;
    private final StockCountProperties properties;
    private final BranchAccess branchAccess;
    private final BranchDirectory branches;
    private final NumberSeriesFacade numbers;
    private final FinancialYearLookup years;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final StockCountMapper mapper;

    StockCountService(StockCountRepository counts, StockCountLineRepository countLines, StockCountQueries store, StockLedger ledger,
            StockCountProperties properties, BranchAccess branchAccess, BranchDirectory branches, NumberSeriesFacade numbers,
            FinancialYearLookup years, AuditRecorder audit, PermissionChecker permissions, Clock clock, StockCountMapper mapper) {
        this.mapper = mapper;
        this.counts = counts;
        this.countLines = countLines;
        this.store = store;
        this.ledger = ledger;
        this.properties = properties;
        this.branchAccess = branchAccess;
        this.branches = branches;
        this.numbers = numbers;
        this.years = years;
        this.audit = audit;
        this.permissions = permissions;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public StockCountOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        var all = branches.branches(tenantId);
        var mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all.stream().map(BranchDirectory.BranchSummary::id).toList());
        return new StockCountOptionsResponse(all.stream().filter(b -> mine.contains(b.id())).map(mapper::toBranch).toList(), properties.maxLines(),
                properties.maxItems(), permissions.has("inventory.count.manage"), permissions.has(POST));
    }

    @Transactional(readOnly = true)
    public StockCountPageResponse list(String status, UUID branchId, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !Set.of("COUNTING", "POSTED", "CANCELLED").contains(st)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_COUNT_STATUS_INVALID", "Status must be COUNTING, POSTED or CANCELLED.");
        }
        var filter = new StockCountQueries.Filter(st, branchId);
        long total = store.count(tenantId, filter);
        long offset = (long) page * size;
        List<StockCountSummaryResponse> rows = offset >= total ? List.of() : store.page(tenantId, filter, (int) offset, size).stream()
                .map(mapper::toSummary).toList();
        return new StockCountPageResponse(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public StockCountDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id));
    }

    // ------------------------------------------------------------------ start, count, post, cancel

    @Transactional
    public Created create(StockCountRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            counts.lockKey("stock-count:" + tenantId + ":" + idempotencyKey);
            StockCount earlier = counts.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return new Created(detail(tenantId, find(tenantId, earlier.getId())), true);
            }
        }
        UUID branch = usableBranch(tenantId, cmd.branchId());
        String scope = cmd.scope() == null ? "ALL" : cmd.scope().trim().toUpperCase(Locale.ROOT);
        if (!scope.equals("ALL") && !scope.equals("ITEMS")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_COUNT_SCOPE_INVALID", "Count the whole branch or chosen medicines.").setProperty("field", "scope");
        }
        List<UUID> items = null;
        if (scope.equals("ITEMS")) {
            items = cmd.itemIds() == null ? List.of() : cmd.itemIds().stream().distinct().toList();
            if (items.isEmpty() || items.size() > properties.maxItems()) {
                throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_COUNT_ITEMS_INVALID", "Choose 1 to " + properties.maxItems() + " medicines to count.").setProperty("field", "itemIds");
            }
        }
        String notes = cmd.notes() == null || cmd.notes().isBlank() ? null : cmd.notes().trim();
        if (notes != null && (notes.length() > 300 || notes.matches(".*\\p{Cntrl}.*"))) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_COUNT_NOTES_INVALID", "Notes can be up to 300 characters, on one line.").setProperty("field", "notes");
        }
        var snapshot = store.snapshot(tenantId, branch, items, properties.maxLines() + 1);
        if (snapshot.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_COUNT_NOTHING_TO_COUNT", "There is no stock to count with these choices.");
        }
        if (snapshot.size() > properties.maxLines()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_COUNT_TOO_MANY_LINES", "That is more than " + properties.maxLines() + " batches. Count by medicines instead.");
        }
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        UUID fyId = years.forBranchOn(branch, today).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_COUNT_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(branch, DOC_TYPE, fyId, null).number();
        UUID id = counts.save(new StockCount(tenantId, branch, fyId, docNo, today, scope, notes, idempotencyKey, userId, now)).getId();
        List<StockCountLine> lines = new ArrayList<>();
        for (var s : snapshot) {
            lines.add(new StockCountLine(tenantId, id, lines.size() + 1, s.itemId(), s.batchId(), s.batchNo(), s.expiry(), s.unitCost(), s.qty(), userId, now));
        }
        countLines.saveAll(lines);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_COUNT, id, "Started stock count " + docNo + " (" + snapshot.size() + " batches)"));
        return new Created(detail(tenantId, store.find(tenantId, id).orElseThrow()), false);
    }

    /** Saves what was counted: a quantity per line, or empty to clear it. Only while counting. */
    @Transactional
    public StockCountDetailResponse enter(UUID id, List<StockCountEntryRequest> entries, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        StockCount count = lock(tenantId, id);
        usableBranch(tenantId, count.getBranchId());
        checkVersion(count, version);
        counting(count);
        if (entries == null || entries.isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_COUNT_ENTRIES_REQUIRED", "Enter at least one counted quantity.").setProperty("field", "entries");
        }
        Instant now = clock.instant();
        Map<UUID, StockCountLine> lines = countLines.findByTenantIdAndCountIdAndIdIn(tenantId, id,
                entries.stream().map(StockCountEntryRequest::lineId).filter(Objects::nonNull).toList()).stream()
                .collect(Collectors.toMap(StockCountLine::getId, l -> l));
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            StockCountEntryRequest e = entries.get(i);
            String at = "entries[" + i + "].countedQty";
            if (e.lineId() == null || !seen.add(e.lineId())) {
                throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_COUNT_ENTRIES_INVALID", "Each line can be entered once.").setProperty("field", at);
            }
            BigDecimal qty = null;
            if (e.countedQty() != null && !e.countedQty().isBlank()) {
                try {
                    qty = new BigDecimal(e.countedQty().trim());
                } catch (NumberFormatException ex) {
                    qty = BigDecimal.valueOf(-1);
                }
                if (qty.signum() < 0 || qty.compareTo(MAX_QTY) >= 0 || qty.scale() > 3) {
                    throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_COUNT_QTY_INVALID", "Enter 0 or more and below 100000, with up to 3 decimals.").setProperty("field", at);
                }
            }
            StockCountLine line = lines.get(e.lineId());
            if (line == null) {
                throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_COUNT_LINE_NOT_FOUND", "One of these lines isn't on this count.").setProperty("field", at);
            }
            line.counted(qty, userId, now);
        }
        count.entered(userId, now);
        return detail(tenantId, find(tenantId, id));
    }

    /** Writes every difference into the ledger and closes the count. */
    @Transactional
    public StockCountDetailResponse post(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        StockCount count = lock(tenantId, id);
        usableBranch(tenantId, count.getBranchId());
        checkVersion(count, version);
        counting(count);
        var lines = store.lines(tenantId, id);
        if (lines.stream().noneMatch(l -> l.countedQty() != null)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_COUNT_NOTHING_COUNTED", "Enter at least one counted quantity before posting.");
        }
        Instant now = clock.instant();
        Posting posting = new Posting(tenantId, count.getBranchId(), "COUNT", "STOCK_COUNT", id, userId, now);
        Map<UUID, BigDecimal> variances = new HashMap<>();
        // In batch order, like every writer of a balance, so two postings can't deadlock.
        for (var l : lines.stream().filter(l -> l.countedQty() != null).sorted(Comparator.comparing(StockCountQueries.Line::batchId)).toList()) {
            BigDecimal variance = l.countedQty().subtract(l.systemQty());
            variances.put(l.id(), variance);
            if (variance.signum() != 0 && !ledger.change(posting, l.batchId(), variance, l.id())) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_COUNT_BALANCE_NEGATIVE",
                        "Batch " + l.batchNo() + " of " + l.itemName() + " has sold since the count began, so this difference would take it below zero. Count it again.");
            }
        }
        countLines.findByTenantIdAndCountId(tenantId, id).forEach(l -> l.differs(variances.get(l.getId())));
        count.post(userId, now);
        long moved = variances.values().stream().filter(v -> v.signum() != 0).count();
        StockCountDetailResponse d = detail(tenantId, find(tenantId, id));
        audit.record(AuditEvent.of(AuditAction.POST, AuditEntity.STOCK_COUNT, id, "Posted stock count " + count.getDocNo() + ": " + moved + " differences, value " + d.totalVarianceValue()));
        return d;
    }

    @Transactional
    public StockCountDetailResponse cancel(UUID id, String reason, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        StockCount count = lock(tenantId, id);
        usableBranch(tenantId, count.getBranchId());
        checkVersion(count, version);
        counting(count);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 200 || why.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_COUNT_REASON_INVALID", "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        count.cancel(why, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.STOCK_COUNT, id, "Cancelled stock count " + count.getDocNo() + ": " + why));
        return detail(tenantId, find(tenantId, id));
    }

    // ------------------------------------------------------------------ helpers

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        Set<UUID> mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
        if (wanted == null && mine.size() == 1) {
            return mine.iterator().next();
        }
        if (wanted == null || !mine.contains(wanted)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_COUNT_BRANCH_INVALID", "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        return wanted;
    }

    private Header find(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(StockCountService::notFound);
    }

    private StockCount lock(UUID tenantId, UUID id) {
        return counts.findForUpdate(tenantId, id).orElseThrow(StockCountService::notFound);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_COUNT_NOT_FOUND", "This count doesn't exist.");
    }

    private static void counting(StockCount count) {
        if (!count.isCounting()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_COUNT_NOT_COUNTING", "This count is " + count.getStatus().toLowerCase(Locale.ROOT) + ", so it can't be changed.");
        }
    }

    private static void checkVersion(StockCount count, long version) {
        if (version != count.getVersion()) {
            throw conflict();
        }
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private StockCountDetailResponse detail(UUID tenantId, Header h) {
        boolean posted = "POSTED".equals(h.status());
        BigDecimal total = BigDecimal.ZERO;
        List<StockCountLineResponse> views = new ArrayList<>();
        for (var l : store.lines(tenantId, h.id())) {
            BigDecimal variance = posted ? l.varianceQty() : l.countedQty() == null ? null : l.countedQty().subtract(l.systemQty());
            BigDecimal value = variance == null ? null : variance.multiply(l.unitCost()).setScale(2, RoundingMode.HALF_UP);
            if (value != null) {
                total = total.add(value);
            }
            views.add(mapper.toLine(l, variance, value));
        }
        return mapper.toDetail(h, total, views);
    }
}

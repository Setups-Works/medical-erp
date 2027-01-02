package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.domain.StockVoucher;
import com.setupsworks.marunthagam.modules.inventory.domain.StockVoucherLine;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockVoucherLineRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockVoucherRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherOptionsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockVoucherSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.StockVoucherMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.BatchPrices;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.LockedBatch;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Posting;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherLineRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock inward / outward vouchers (IJX-01): stock that moves without a purchase or a sale. Inward: samples or free goods received
 * from a company (a batch with its number, expiry, MRP and cost, which may be 0). Outward: samples given, own use, a donation
 * (from batches the branch holds). A voucher posts at once with ledger rows only (VOUCHER_IN / VOUCHER_OUT), takes a number from the
 * branch's SV series, is never edited, and a wrong one is reversed with opposite rows. Needs inventory.voucher.view / .manage and
 * work at the branch. Rules (builder's, confidence C): an inward batch must not be expired; an outward line takes an active,
 * unexpired batch and never more than it holds; one line per batch; the reasons are platform lists; a reversal of an inward
 * voucher is refused when its stock has since been used.
 */
@Service
public class StockVoucherService {

    static final String IN_REASONS = "stock_voucher_in_reason";
    static final String OUT_REASONS = "stock_voucher_out_reason";
    private static final String DOC_TYPE = "SV";
    private static final String SOURCE = "STOCK_VOUCHER";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");
    private static final BigDecimal MAX_MONEY = new BigDecimal("10000000000");

    /** What was posted, and whether an earlier request with the same key had posted it. */
    public record Created(StockVoucherDetailResponse voucher, boolean replayed) {
    }

    private final StockVoucherRepository vouchers;
    private final StockVoucherLineRepository voucherLines;
    private final StockVoucherQueries store;
    private final StockLedger ledger;
    private final LookupLists lookups;
    private final CatalogFacade catalog;
    private final BranchAccess branchAccess;
    private final BranchDirectory branches;
    private final NumberSeriesFacade numbers;
    private final FinancialYearLookup years;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final StockVoucherMapper mapper;

    StockVoucherService(StockVoucherRepository vouchers, StockVoucherLineRepository voucherLines, StockVoucherQueries store,
            StockLedger ledger, LookupLists lookups, CatalogFacade catalog, BranchAccess branchAccess, BranchDirectory branches,
            NumberSeriesFacade numbers, FinancialYearLookup years, AuditRecorder audit, PermissionChecker permissions, Clock clock, StockVoucherMapper mapper) {
        this.mapper = mapper;
        this.vouchers = vouchers;
        this.voucherLines = voucherLines;
        this.store = store;
        this.ledger = ledger;
        this.lookups = lookups;
        this.catalog = catalog;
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
    public StockVoucherOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        var all = branches.branches(tenantId);
        var mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all.stream().map(BranchDirectory.BranchSummary::id).toList());
        return new StockVoucherOptionsResponse(all.stream().filter(b -> mine.contains(b.id())).map(mapper::toBranch).toList(),
                lookups.options(IN_REASONS), lookups.options(OUT_REASONS), MAX_LINES, permissions.has("inventory.voucher.manage"));
    }

    private static final int MAX_LINES = 200;

    @Transactional(readOnly = true)
    public StockVoucherPageResponse list(String direction, String status, UUID branchId, String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String dir = direction == null || direction.isBlank() ? null : direction.trim().toUpperCase(Locale.ROOT);
        if (dir != null && !dir.equals("IN") && !dir.equals("OUT")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_DIRECTION_INVALID", "Direction must be IN or OUT.");
        }
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("POSTED") && !st.equals("REVERSED")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_STATUS_INVALID", "Status must be POSTED or REVERSED.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        String like = search.isEmpty() ? null : SearchText.contains(search);
        var filter = new StockVoucherQueries.Filter(dir, st, branchId, like);
        long total = store.count(tenantId, filter);
        long offset = (long) page * size;
        List<StockVoucherSummaryResponse> rows = offset >= total ? List.of() : store.page(tenantId, filter, (int) offset, size).stream()
                .map(h -> mapper.toSummary(h, label(h))).toList();
        return new StockVoucherPageResponse(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public StockVoucherDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id));
    }

    // ------------------------------------------------------------------ post and reverse

    @Transactional
    public Created create(StockVoucherRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            vouchers.lockKey("stock-voucher:" + tenantId + ":" + idempotencyKey);
            StockVoucher earlier = vouchers.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return new Created(detail(tenantId, find(tenantId, earlier.getId())), true);
            }
        }
        String dir = cmd.direction() == null ? "" : cmd.direction().trim().toUpperCase(Locale.ROOT);
        if (!dir.equals("IN") && !dir.equals("OUT")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_DIRECTION_INVALID", "Choose inward or outward.").setProperty("field", "direction");
        }
        boolean in = dir.equals("IN");
        UUID branch = usableBranch(tenantId, cmd.branchId());
        String reason = cmd.reasonCode() == null ? "" : cmd.reasonCode().trim();
        if (!lookups.contains(in ? IN_REASONS : OUT_REASONS, reason)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_REASON_INVALID", "Choose the reason from the list.").setProperty("field", "reasonCode");
        }
        String party = text(cmd.partyName(), "partyName", 200);
        String reference = text(cmd.reference(), "reference", 60);
        String notes = text(cmd.notes(), "notes", 300);
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_LINES_REQUIRED", "Add at least one medicine.").setProperty("field", "lines");
        }
        if (cmd.lines().size() > MAX_LINES) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_TOO_MANY_LINES", "A voucher can have at most " + MAX_LINES + " lines. Split it.").setProperty("field", "lines");
        }
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        UUID fyId = years.forBranchOn(branch, today).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_VOUCHER_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(branch, DOC_TYPE, fyId, null).number();
        StockVoucher voucher = vouchers.save(new StockVoucher(tenantId, branch, fyId, docNo, today, dir, reason, party, reference, notes, idempotencyKey, userId, now));
        UUID id = voucher.getId();
        Posting posting = new Posting(tenantId, branch, in ? "VOUCHER_IN" : "VOUCHER_OUT", SOURCE, id, userId, now);
        Map<UUID, LockedBatch> held = in ? Map.of()
                : ledger.lockAt(tenantId, branch, cmd.lines().stream().map(StockVoucherLineRequest::batchId), userId, now);
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < cmd.lines().size(); i++) {
            StockVoucherLineRequest l = cmd.lines().get(i);
            String at = "lines[" + i + "].";
            BigDecimal qty = number(l.qty(), at + "qty", MAX_QTY, 3, false);
            if (in) {
                inward(posting, i + 1, l, qty, today, at, seen);
            } else {
                outward(posting, i + 1, l.batchId() == null ? null : held.get(l.batchId()), qty, today, at, seen);
            }
        }
        StockVoucherDetailResponse d = detail(tenantId, find(tenantId, id));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_VOUCHER, id, "Stock " + (in ? "inward" : "outward") + " voucher " + docNo + " (" + d.reasonLabel() + ")"));
        return new Created(d, false);
    }

    private void inward(Posting posting, int no, StockVoucherLineRequest l, BigDecimal qty, LocalDate today, String at, Set<UUID> seen) {
        var item = l.itemId() == null ? null : catalog.findItem(l.itemId()).orElse(null);
        if (item == null) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_VOUCHER_ITEM_NOT_FOUND", "One of the medicines doesn't exist.").setProperty("field", at + "itemId");
        }
        if (!item.active()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_VOUCHER_ITEM_INACTIVE", item.name() + " is switched off.").setProperty("field", at + "itemId");
        }
        String batchNo = l.batchNo() == null ? "" : l.batchNo().trim();
        if (batchNo.isEmpty() || batchNo.length() > 40 || batchNo.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_BATCH_INVALID", "Enter the batch number (up to 40 characters).").setProperty("field", at + "batchNo");
        }
        if (l.expiry() == null || l.expiry().isBefore(today)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_VOUCHER_EXPIRED", "Expired stock can't be received. Check the expiry date.").setProperty("field", at + "expiry");
        }
        BigDecimal mrp = number(l.mrp(), at + "mrp", MAX_MONEY, 4, false);
        BigDecimal cost = l.unitCost() == null || l.unitCost().isBlank() ? BigDecimal.ZERO : number(l.unitCost(), at + "unitCost", MAX_MONEY, 4, true);
        UUID batch = ledger.batch(posting, new BatchPrices(item.id(), batchNo, l.expiry(), mrp, null, null, null, cost, cost), false);
        if (!seen.add(batch)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_VOUCHER_DUPLICATE_BATCH", "This batch is already on the voucher. Change its quantity instead.").setProperty("field", at + "batchNo");
        }
        StockVoucherLine line = voucherLines.save(new StockVoucherLine(posting.tenantId(), posting.sourceId(), no, item.id(), batch, batchNo, l.expiry(),
                mrp, cost, qty, posting.by(), posting.at()));
        ledger.add(posting, batch, qty, line.getId());
    }

    private void outward(Posting posting, int no, LockedBatch b, BigDecimal qty, LocalDate today, String at, Set<UUID> seen) {
        if (b == null) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_VOUCHER_BATCH_NOT_FOUND", "One of the batches isn't in this branch.").setProperty("field", at + "batchId");
        }
        if (!seen.add(b.id())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_VOUCHER_DUPLICATE_BATCH", "This batch is already on the voucher. Change its quantity instead.").setProperty("field", at + "batchId");
        }
        if (!"ACTIVE".equals(b.status()) || b.expiryDate().isBefore(today)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_VOUCHER_BATCH_NOT_USABLE", "Batch " + b.batchNo() + " is expired, blocked or recalled, so it can't be given out here.").setProperty("field", at + "batchId");
        }
        StockVoucherLine line = voucherLines.save(new StockVoucherLine(posting.tenantId(), posting.sourceId(), no, b.itemId(), b.id(), b.batchNo(),
                b.expiryDate(), b.mrp(), BigDecimal.ZERO, qty, posting.by(), posting.at()));
        if (!ledger.take(posting, b.id(), qty, line.getId())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_INSUFFICIENT_STOCK", "Batch " + b.batchNo() + " doesn't hold that much.").setProperty("field", at + "qty");
        }
    }

    /** Reverses a posted voucher with opposite ledger rows; an inward one only while its stock is still there. */
    @Transactional
    public StockVoucherDetailResponse reverse(UUID id, String reason, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        StockVoucher voucher = vouchers.findForUpdate(tenantId, id).orElseThrow(StockVoucherService::notFound);
        usableBranch(tenantId, voucher.getBranchId());
        if (version != voucher.getVersion()) {
            throw conflict();
        }
        if (!voucher.isPosted()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_VOUCHER_NOT_POSTED", "This voucher is already reversed.");
        }
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 200 || why.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_REASON_TEXT_INVALID", "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        Instant now = clock.instant();
        boolean in = voucher.isInward();
        Posting posting = new Posting(tenantId, voucher.getBranchId(), in ? "VOUCHER_OUT" : "VOUCHER_IN", SOURCE, id, userId, now);
        for (StockVoucherLine l : voucherLines.findByTenantIdAndVoucherIdOrderByLineNo(tenantId, id)) {
            if (!in) {
                ledger.add(posting, l.getBatchId(), l.getQty(), l.getId());
            } else if (!ledger.take(posting, l.getBatchId(), l.getQty(), l.getId())) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_STOCK_ALREADY_USED",
                        "Some of this stock has already been sold or moved, so the voucher can't be reversed. Use a stock adjustment instead.");
            }
        }
        voucher.reverse(why, userId, now);
        audit.record(AuditEvent.of(AuditAction.REVERSE, AuditEntity.STOCK_VOUCHER, id, "Reversed stock voucher " + voucher.getDocNo() + ": " + why));
        return detail(tenantId, find(tenantId, id));
    }

    // ------------------------------------------------------------------ helpers

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        Set<UUID> mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
        if (wanted == null || !mine.contains(wanted)) {
            if (wanted == null && mine.size() == 1) {
                return mine.iterator().next();
            }
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_BRANCH_INVALID", "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        return wanted;
    }

    private Header find(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(StockVoucherService::notFound);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_VOUCHER_NOT_FOUND", "This voucher doesn't exist.");
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static BigDecimal number(String text, String field, BigDecimal max, int scale, boolean zeroOk) {
        try {
            BigDecimal v = new BigDecimal(text == null ? "" : text.trim());
            if ((zeroOk ? v.signum() >= 0 : v.signum() > 0) && v.compareTo(max) < 0 && v.scale() <= scale) {
                return v;
            }
        } catch (NumberFormatException ignored) {
            // falls through
        }
        throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_NUMBER_INVALID",
                (zeroOk ? "Enter 0 or more" : "Enter an amount above 0") + ", with up to " + scale + " decimals.").setProperty("field", field);
    }

    private static String text(String v, String field, int max) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.trim();
        if (t.length() > max || t.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_VOUCHER_TEXT_INVALID", "Keep this under " + max + " characters, on one line.").setProperty("field", field);
        }
        return t;
    }

    private String label(Header h) {
        return lookups.options("IN".equals(h.direction()) ? IN_REASONS : OUT_REASONS).stream().filter(o -> o.code().equals(h.reasonCode())).map(LookupItem::label).findFirst().orElse(h.reasonCode());
    }

    private StockVoucherDetailResponse detail(UUID tenantId, Header h) {
        return mapper.toDetail(h, label(h), store.lines(tenantId, h.id()).stream().map(mapper::toLine).toList());
    }
}

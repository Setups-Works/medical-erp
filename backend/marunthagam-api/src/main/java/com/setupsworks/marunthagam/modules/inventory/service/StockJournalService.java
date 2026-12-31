package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.domain.JournalCosting;
import com.setupsworks.marunthagam.modules.inventory.repository.StockJournalStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockJournalStore.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherStore.BatchRow;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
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
 * Stock journal (IJX-02): convert or repack, for example bulk into loose packs. In one transaction it takes from active,
 * unexpired batches of the branch (JOURNAL_OUT) and makes batches (JOURNAL_IN). A made batch may not expire after the
 * earliest batch used, and the cost taken is carried over ({@link JournalCosting}). Posted journals are never edited.
 */
@Service
public class StockJournalService {

    public static final String VIEW = "inventory.journal.view";
    public static final String MANAGE = "inventory.journal.manage";
    private static final String DOC_TYPE = "SJ";
    private static final String SOURCE = "STOCK_JOURNAL";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");
    private static final BigDecimal MAX_MONEY = new BigDecimal("10000000000");
    private static final int MAX_LINES = 100;

    @Schema(name = "StockJournalSummary")
    public record Summary(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String status) {
    }

    @Schema(name = "StockJournalPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "StockJournalLine")
    public record LineView(String side, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiry,
            String mrp, String unitCost, String qty) {
    }

    @Schema(name = "StockJournalDetail")
    public record Detail(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String notes, String status,
            Instant reversedAt, String reverseReason, long version, List<LineView> lines) {
    }

    @Schema(name = "StockJournalTake")
    public record Take(UUID batchId, String qty) {
    }

    @Schema(name = "StockJournalMake")
    public record Make(UUID itemId, String batchNo, LocalDate expiry, String mrp, String qty) {
    }

    @Schema(name = "StockJournalNew")
    public record NewJournal(UUID branchId, String notes, List<Take> takes, List<Make> makes) {
    }

    @Schema(name = "StockJournalBranch")
    public record BranchOption(UUID id, String name, String code) {
    }

    @Schema(name = "StockJournalOptions")
    public record Options(List<BranchOption> branches, int maxLines, boolean canManage) {
    }

    @Schema(name = "StockJournalCreated")
    public record Created(Detail journal, boolean replayed) {
    }

    private final StockJournalStore store;
    private final StockVoucherStore stock;
    private final CatalogFacade catalog;
    private final BranchAccess branchAccess;
    private final BranchDirectory branches;
    private final NumberSeriesFacade numbers;
    private final FinancialYearLookup years;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;

    StockJournalService(StockJournalStore store, StockVoucherStore stock, CatalogFacade catalog, BranchAccess branchAccess,
            BranchDirectory branches, NumberSeriesFacade numbers, FinancialYearLookup years, AuditRecorder audit,
            PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.stock = stock;
        this.catalog = catalog;
        this.branchAccess = branchAccess;
        this.branches = branches;
        this.numbers = numbers;
        this.years = years;
        this.audit = audit;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        return new Options(branches.branches(tenantId).stream().filter(b -> mine.contains(b.id()))
                .map(b -> new BranchOption(b.id(), b.name(), b.code())).toList(), MAX_LINES, permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public Page list(String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        String like = search.isEmpty() ? null : "%" + search.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        long total = store.count(tenantId, like);
        List<Summary> rows = store.page(tenantId, like, (long) page * size, size).stream()
                .map(h -> new Summary(h.id(), h.docNo(), h.docDate(), h.branchId(), h.branchName(), h.status())).toList();
        return new Page(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    @Transactional
    public Created create(NewJournal cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return new Created(detail(tenantId, earlier), true);
            }
        }
        UUID branch = usableBranch(tenantId, cmd.branchId());
        String notes = notes(cmd.notes());
        int takes = count(cmd.takes(), "takes", "Choose at least one batch to take from.");
        int makes = count(cmd.makes(), "makes", "Add at least one pack to make.");
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        UUID fyId = years.forBranchOn(branch, today).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY,
                "INVENTORY_JOURNAL_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books."))
                .id();
        String docNo = numbers.next(branch, DOC_TYPE, fyId, null).number();
        UUID id = Uuids.v7();
        try {
            store.insertHeader(tenantId, id, branch, fyId, docNo, today, notes, idempotencyKey, userId, now);
        } catch (DuplicateKeyException e) {
            Header earlier = idempotencyKey == null ? null : store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return new Created(detail(tenantId, earlier), true);
        }

        Set<UUID> used = new HashSet<>();
        BigDecimal totalCost = BigDecimal.ZERO;
        LocalDate latestExpiry = null;
        for (int i = 0; i < takes; i++) {
            Take take = cmd.takes().get(i);
            String at = "takes[" + i + "].";
            BigDecimal qty = number(take.qty(), at + "qty", MAX_QTY, 3);
            BatchRow b = take.batchId() == null ? null : stock.lockBatch(tenantId, branch, take.batchId()).orElse(null);
            if (b == null) {
                throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_JOURNAL_BATCH_NOT_FOUND", "One of the batches isn't in this branch.")
                        .setProperty("field", at + "batchId");
            }
            if (!used.add(b.id())) {
                throw duplicate(at + "batchId");
            }
            if (!"ACTIVE".equals(b.status()) || b.expiry().isBefore(today)) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_JOURNAL_BATCH_NOT_USABLE",
                        "Batch " + b.batchNo() + " is expired, blocked or recalled, so it can't be repacked.").setProperty("field", at + "batchId");
            }
            BigDecimal cost = store.unitCost(tenantId, b.id());
            UUID line = store.insertLine(tenantId, id, "OUT", i + 1, b.itemId(), b.id(), b.batchNo(), b.expiry(), b.mrp(), cost, qty, userId, now);
            if (!stock.debit(SOURCE, tenantId, branch, b.id(), qty, "JOURNAL_OUT", id, line, userId, now)) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_INSUFFICIENT_STOCK", "Batch " + b.batchNo() + " doesn't hold that much.")
                        .setProperty("field", at + "qty");
            }
            totalCost = totalCost.add(cost.multiply(qty));
            latestExpiry = latestExpiry == null || b.expiry().isBefore(latestExpiry) ? b.expiry() : latestExpiry;
        }

        List<JournalCosting.Output> outputs = new ArrayList<>();
        for (int i = 0; i < makes; i++) {
            Make m = cmd.makes().get(i);
            outputs.add(new JournalCosting.Output(number(m.qty(), "makes[" + i + "].qty", MAX_QTY, 3),
                    number(m.mrp(), "makes[" + i + "].mrp", MAX_MONEY, 4)));
        }
        List<BigDecimal> costs = JournalCosting.unitCosts(totalCost, outputs);
        for (int i = 0; i < makes; i++) {
            make(tenantId, branch, id, i, cmd.makes().get(i), outputs.get(i), costs.get(i), latestExpiry, today, used, userId, now);
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_JOURNAL, id, "Stock journal " + docNo));
        return new Created(detail(tenantId, store.find(tenantId, id, false).orElseThrow()), false);
    }

    private void make(UUID tenantId, UUID branch, UUID id, int i, Make m, JournalCosting.Output output, BigDecimal cost,
            LocalDate latestExpiry, LocalDate today, Set<UUID> used, UUID userId, Instant now) {
        String at = "makes[" + i + "].";
        var item = m.itemId() == null ? null : catalog.findItem(m.itemId()).orElse(null);
        if (item == null || !item.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_JOURNAL_ITEM_NOT_USABLE",
                    "Choose a medicine that exists and is switched on.").setProperty("field", at + "itemId");
        }
        String batchNo = m.batchNo() == null ? "" : m.batchNo().trim();
        if (batchNo.isEmpty() || batchNo.length() > 40 || batchNo.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_JOURNAL_BATCH_INVALID", "Enter the batch number (up to 40 characters).")
                    .setProperty("field", at + "batchNo");
        }
        if (m.expiry() == null || m.expiry().isBefore(today) || m.expiry().isAfter(latestExpiry)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_JOURNAL_EXPIRY_INVALID",
                    "The expiry can't be past, or later than the earliest batch you used (" + latestExpiry + ").")
                    .setProperty("field", at + "expiry");
        }
        UUID batch = stock.receiveBatch(tenantId, branch, item.id(), batchNo, m.expiry(), output.mrp(), cost, userId, now);
        if (!used.add(batch)) {
            throw duplicate(at + "batchNo");
        }
        UUID line = store.insertLine(tenantId, id, "IN", i + 1, item.id(), batch, batchNo, m.expiry(), output.mrp(), cost, output.qty(), userId, now);
        stock.credit(SOURCE, tenantId, branch, batch, output.qty(), "JOURNAL_IN", id, line, userId, now);
    }

    /** Opposite ledger rows: only while everything the journal made is still in stock. */
    @Transactional
    public Detail reverse(UUID id, String reason, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header h = find(tenantId, id, true);
        usableBranch(tenantId, h.branchId());
        if (Versions.fromIfMatch(ifMatch) != h.version()) {
            throw conflict();
        }
        if (!"POSTED".equals(h.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_JOURNAL_NOT_POSTED", "This journal is already reversed.");
        }
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 200 || why.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_JOURNAL_REASON_TEXT_INVALID", "Give a reason of 3 to 200 characters.")
                    .setProperty("field", "reason");
        }
        Instant now = clock.instant();
        for (var l : store.lines(tenantId, id)) {
            if ("IN".equals(l.side())) {
                if (!stock.debit(SOURCE, tenantId, h.branchId(), l.batchId(), l.qty(), "JOURNAL_OUT", id, l.id(), userId, now)) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_STOCK_ALREADY_USED",
                            "Some of the packs made have already been sold or moved, so the journal can't be reversed.");
                }
            } else {
                stock.credit(SOURCE, tenantId, h.branchId(), l.batchId(), l.qty(), "JOURNAL_IN", id, l.id(), userId, now);
            }
        }
        if (!store.reverse(tenantId, id, h.version(), why, userId, now)) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.REVERSE, AuditEntity.STOCK_JOURNAL, id, "Reversed stock journal " + h.docNo() + ": " + why));
        return detail(tenantId, find(tenantId, id, false));
    }

    private Set<UUID> mine(UUID tenantId) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        if (wanted == null || !mine(tenantId).contains(wanted)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_JOURNAL_BRANCH_INVALID", "Choose one of the branches you work at.")
                    .setProperty("field", "branchId");
        }
        return wanted;
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "INVENTORY_JOURNAL_NOT_FOUND", "This journal doesn't exist."));
    }

    private static int count(List<?> lines, String field, String empty) {
        if (lines == null || lines.isEmpty() || lines.size() > MAX_LINES) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_JOURNAL_LINES_INVALID",
                    lines == null || lines.isEmpty() ? empty : "A journal can have at most " + MAX_LINES + " lines on each side.")
                    .setProperty("field", field);
        }
        return lines.size();
    }

    private static MarunthagamException duplicate(String field) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_JOURNAL_DUPLICATE_BATCH",
                "A batch can be on a journal only once.").setProperty("field", field);
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static String notes(String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.trim();
        if (t.length() > 300 || t.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_JOURNAL_TEXT_INVALID", "Keep the notes under 300 characters, on one line.")
                    .setProperty("field", "notes");
        }
        return t;
    }

    private static BigDecimal number(String text, String field, BigDecimal max, int scale) {
        try {
            BigDecimal v = new BigDecimal(text == null ? "" : text.trim());
            if (v.signum() > 0 && v.compareTo(max) < 0 && v.scale() <= scale) {
                return v;
            }
        } catch (NumberFormatException ignored) {
            // falls through
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_JOURNAL_NUMBER_INVALID",
                "Enter a number above 0, with up to " + scale + " decimals.").setProperty("field", field);
    }

    private Detail detail(UUID tenantId, Header h) {
        List<LineView> lines = store.lines(tenantId, h.id()).stream().map(l -> new LineView(l.side(), l.lineNo(), l.itemId(), l.itemName(),
                l.batchId(), l.batchNo(), l.expiry(), l.mrp().toPlainString(), l.unitCost().toPlainString(), l.qty().toPlainString())).toList();
        return new Detail(h.id(), h.docNo(), h.docDate(), h.branchId(), h.branchName(), h.notes(), h.status(), h.reversedAt(),
                h.reverseReason(), h.version(), lines);
    }
}

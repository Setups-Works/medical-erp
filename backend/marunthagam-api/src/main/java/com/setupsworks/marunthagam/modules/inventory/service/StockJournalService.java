package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
import com.setupsworks.marunthagam.modules.inventory.domain.JournalCosting;
import com.setupsworks.marunthagam.modules.inventory.domain.StockJournal;
import com.setupsworks.marunthagam.modules.inventory.domain.StockJournalLine;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockJournalMakeRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockJournalRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockJournalTakeRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalOptionsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockJournalSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.StockJournalMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.StockJournalLineRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockJournalQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockJournalQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockJournalRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.BatchPrices;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.LockedBatch;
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
 * Stock journal (IJX-02): convert or repack, for example bulk into loose packs. In one transaction it takes from active,
 * unexpired batches of the branch (JOURNAL_OUT) and makes batches (JOURNAL_IN). A made batch may not expire after the
 * earliest batch used, and the cost taken is carried over ({@link JournalCosting}). Posted journals are never edited.
 */
@Service
public class StockJournalService {

    private static final String DOC_TYPE = "SJ";
    private static final String SOURCE = "STOCK_JOURNAL";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");
    private static final BigDecimal MAX_MONEY = new BigDecimal("10000000000");
    private static final int MAX_LINES = 100;

    /** What was posted, and whether an earlier request with the same key had posted it. */
    public record Created(StockJournalDetailResponse journal, boolean replayed) {
    }

    private final StockJournalRepository journals;
    private final StockJournalLineRepository journalLines;
    private final StockJournalQueries store;
    private final StockLedger ledger;
    private final CatalogFacade catalog;
    private final BranchAccess branchAccess;
    private final BranchDirectory branches;
    private final NumberSeriesFacade numbers;
    private final FinancialYearLookup years;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final StockJournalMapper mapper;

    StockJournalService(StockJournalRepository journals, StockJournalLineRepository journalLines, StockJournalQueries store,
            StockLedger ledger, CatalogFacade catalog, BranchAccess branchAccess,
            BranchDirectory branches, NumberSeriesFacade numbers, FinancialYearLookup years, AuditRecorder audit,
            PermissionChecker permissions, Clock clock, StockJournalMapper mapper) {
        this.mapper = mapper;
        this.journals = journals;
        this.journalLines = journalLines;
        this.store = store;
        this.ledger = ledger;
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
    public StockJournalOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        return new StockJournalOptionsResponse(branches.branches(tenantId).stream().filter(b -> mine.contains(b.id()))
                .map(mapper::toBranch).toList(), MAX_LINES, permissions.has("inventory.journal.manage"));
    }

    @Transactional(readOnly = true)
    public StockJournalPageResponse list(String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = q == null ? "" : q.trim();
        String like = search.isEmpty() ? null : SearchText.contains(search);
        long total = store.count(tenantId, like);
        List<StockJournalSummaryResponse> rows = store.page(tenantId, like, (long) page * size, size).stream()
                .map(mapper::toSummary).toList();
        return new StockJournalPageResponse(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public StockJournalDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id));
    }

    @Transactional
    public Created create(StockJournalRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            journals.lockKey("stock-journal:" + tenantId + ":" + idempotencyKey);
            StockJournal earlier = journals.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return new Created(detail(tenantId, find(tenantId, earlier.getId())), true);
            }
        }
        UUID branch = usableBranch(tenantId, cmd.branchId());
        String notes = notes(cmd.notes());
        int takes = count(cmd.takes(), "takes", "Choose at least one batch to take from.");
        int makes = count(cmd.makes(), "makes", "Add at least one pack to make.");
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        UUID fyId = years.forBranchOn(branch, today).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION,
                "INVENTORY_JOURNAL_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books."))
                .id();
        String docNo = numbers.next(branch, DOC_TYPE, fyId, null).number();
        UUID id = journals.save(new StockJournal(tenantId, branch, fyId, docNo, today, notes, idempotencyKey, userId, now)).getId();
        Posting out = new Posting(tenantId, branch, "JOURNAL_OUT", SOURCE, id, userId, now);
        Posting in = new Posting(tenantId, branch, "JOURNAL_IN", SOURCE, id, userId, now);
        Map<UUID, LockedBatch> held = ledger.lockAt(tenantId, branch, cmd.takes().stream().map(StockJournalTakeRequest::batchId), userId, now);
        Set<UUID> used = new HashSet<>();
        BigDecimal totalCost = BigDecimal.ZERO;
        LocalDate latestExpiry = null;
        for (int i = 0; i < takes; i++) {
            StockJournalTakeRequest take = cmd.takes().get(i);
            String at = "takes[" + i + "].";
            BigDecimal qty = number(take.qty(), at + "qty", MAX_QTY, 3);
            LockedBatch b = take.batchId() == null ? null : held.get(take.batchId());
            if (b == null) {
                throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_JOURNAL_BATCH_NOT_FOUND", "One of the batches isn't in this branch.")
                        .setProperty("field", at + "batchId");
            }
            if (!used.add(b.id())) {
                throw duplicate(at + "batchId");
            }
            if (!"ACTIVE".equals(b.status()) || b.expiryDate().isBefore(today)) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_JOURNAL_BATCH_NOT_USABLE",
                        "Batch " + b.batchNo() + " is expired, blocked or recalled, so it can't be repacked.").setProperty("field", at + "batchId");
            }
            StockJournalLine line = journalLines.save(new StockJournalLine(tenantId, id, "OUT", i + 1, b.itemId(), b.id(), b.batchNo(), b.expiryDate(),
                    b.mrp(), b.unitCost(), qty, userId, now));
            if (!ledger.take(out, b.id(), qty, line.getId())) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_INSUFFICIENT_STOCK", "Batch " + b.batchNo() + " doesn't hold that much.")
                        .setProperty("field", at + "qty");
            }
            totalCost = totalCost.add(b.unitCost().multiply(qty));
            latestExpiry = latestExpiry == null || b.expiryDate().isBefore(latestExpiry) ? b.expiryDate() : latestExpiry;
        }

        List<JournalCosting.Output> outputs = new ArrayList<>();
        for (int i = 0; i < makes; i++) {
            StockJournalMakeRequest m = cmd.makes().get(i);
            outputs.add(new JournalCosting.Output(number(m.qty(), "makes[" + i + "].qty", MAX_QTY, 3),
                    number(m.mrp(), "makes[" + i + "].mrp", MAX_MONEY, 4)));
        }
        List<BigDecimal> costs = JournalCosting.unitCosts(totalCost, outputs);
        for (int i = 0; i < makes; i++) {
            make(in, i, cmd.makes().get(i), outputs.get(i), costs.get(i), latestExpiry, today, used);
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_JOURNAL, id, "Stock journal " + docNo));
        return new Created(detail(tenantId, find(tenantId, id)), false);
    }

    private void make(Posting in, int i, StockJournalMakeRequest m, JournalCosting.Output output, BigDecimal cost, LocalDate latestExpiry,
            LocalDate today, Set<UUID> used) {
        String at = "makes[" + i + "].";
        var item = m.itemId() == null ? null : catalog.findItem(m.itemId()).orElse(null);
        if (item == null || !item.active()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_JOURNAL_ITEM_NOT_USABLE",
                    "Choose a medicine that exists and is switched on.").setProperty("field", at + "itemId");
        }
        String batchNo = m.batchNo() == null ? "" : m.batchNo().trim();
        if (batchNo.isEmpty() || batchNo.length() > 40 || batchNo.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_JOURNAL_BATCH_INVALID", "Enter the batch number (up to 40 characters).")
                    .setProperty("field", at + "batchNo");
        }
        if (m.expiry() == null || m.expiry().isBefore(today) || m.expiry().isAfter(latestExpiry)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_JOURNAL_EXPIRY_INVALID",
                    "The expiry can't be past, or later than the earliest batch you used (" + latestExpiry + ").")
                    .setProperty("field", at + "expiry");
        }
        UUID batch = ledger.batch(in, new BatchPrices(item.id(), batchNo, m.expiry(), output.mrp(), null, null, null, cost, cost), false);
        if (!used.add(batch)) {
            throw duplicate(at + "batchNo");
        }
        StockJournalLine line = journalLines.save(new StockJournalLine(in.tenantId(), in.sourceId(), "IN", i + 1, item.id(), batch, batchNo, m.expiry(),
                output.mrp(), cost, output.qty(), in.by(), in.at()));
        ledger.add(in, batch, output.qty(), line.getId());
    }

    /** Opposite ledger rows: only while everything the journal made is still in stock. */
    @Transactional
    public StockJournalDetailResponse reverse(UUID id, String reason, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        StockJournal journal = journals.findForUpdate(tenantId, id).orElseThrow(StockJournalService::notFound);
        usableBranch(tenantId, journal.getBranchId());
        if (version != journal.getVersion()) {
            throw conflict();
        }
        if (!journal.isPosted()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_JOURNAL_NOT_POSTED", "This journal is already reversed.");
        }
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 200 || why.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_JOURNAL_REASON_TEXT_INVALID", "Give a reason of 3 to 200 characters.")
                    .setProperty("field", "reason");
        }
        Instant now = clock.instant();
        Posting out = new Posting(tenantId, journal.getBranchId(), "JOURNAL_OUT", SOURCE, id, userId, now);
        Posting in = new Posting(tenantId, journal.getBranchId(), "JOURNAL_IN", SOURCE, id, userId, now);
        for (StockJournalLine l : journalLines.findByTenantIdAndJournalIdOrderBySideDescLineNo(tenantId, id)) {
            if (!l.isMade()) {
                ledger.add(in, l.getBatchId(), l.getQty(), l.getId());
            } else if (!ledger.take(out, l.getBatchId(), l.getQty(), l.getId())) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_STOCK_ALREADY_USED",
                        "Some of the packs made have already been sold or moved, so the journal can't be reversed.");
            }
        }
        journal.reverse(why, userId, now);
        audit.record(AuditEvent.of(AuditAction.REVERSE, AuditEntity.STOCK_JOURNAL, id, "Reversed stock journal " + journal.getDocNo() + ": " + why));
        return detail(tenantId, find(tenantId, id));
    }

    private Set<UUID> mine(UUID tenantId) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        if (wanted == null || !mine(tenantId).contains(wanted)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_JOURNAL_BRANCH_INVALID", "Choose one of the branches you work at.")
                    .setProperty("field", "branchId");
        }
        return wanted;
    }

    private Header find(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(StockJournalService::notFound);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_JOURNAL_NOT_FOUND", "This journal doesn't exist.");
    }

    private static int count(List<?> lines, String field, String empty) {
        if (lines == null || lines.isEmpty() || lines.size() > MAX_LINES) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_JOURNAL_LINES_INVALID",
                    lines == null || lines.isEmpty() ? empty : "A journal can have at most " + MAX_LINES + " lines on each side.")
                    .setProperty("field", field);
        }
        return lines.size();
    }

    private static MarunthagamException duplicate(String field) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_JOURNAL_DUPLICATE_BATCH",
                "A batch can be on a journal only once.").setProperty("field", field);
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static String notes(String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.trim();
        if (t.length() > 300 || t.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_JOURNAL_TEXT_INVALID", "Keep the notes under 300 characters, on one line.")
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
        throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_JOURNAL_NUMBER_INVALID",
                "Enter a number above 0, with up to " + scale + " decimals.").setProperty("field", field);
    }

    private StockJournalDetailResponse detail(UUID tenantId, Header h) {
        return mapper.toDetail(h, store.lines(tenantId, h.id()).stream().map(mapper::toLine).toList());
    }
}

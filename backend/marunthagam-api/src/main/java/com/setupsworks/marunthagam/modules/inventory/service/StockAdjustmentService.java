package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.DamagedStock;
import com.setupsworks.marunthagam.modules.inventory.domain.AdjustmentRules;
import com.setupsworks.marunthagam.modules.inventory.domain.AdjustmentStatus;
import com.setupsworks.marunthagam.modules.inventory.domain.StockAdjustment;
import com.setupsworks.marunthagam.modules.inventory.domain.StockAdjustmentLine;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.request.AdjustmentStatusFilter;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockAdjustmentLineRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockAdjustmentRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.StockAdjustmentMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentLineRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentQueries.BatchInfo;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentQueries.Reason;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockAdjustmentRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.LockedBatch;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Posting;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock adjustment (/inventory/adjustments, INV-07), the first writer of the stock ledger.
 *
 * <p>Flow: a person with {@code inventory.adjustment.create} records an adjustment (PENDING_APPROVAL, stock untouched).
 * A DIFFERENT person with {@code inventory.adjustment.approve} approves it: in one transaction every line becomes an
 * {@code inventory_movement} (type ADJUSTMENT, source STOCK_ADJUSTMENT) and moves {@code stock_balance}, the balance
 * rows locked FOR UPDATE in batch id order. Or they reject it (a reason is required). Only the creator cancels, only
 * while pending. A decided adjustment is final (a database trigger too); a wrong approved one is corrected with
 * another adjustment.
 *
 * <p>Rules chosen by the builder, NOT confirmed (Prakalya to confirm): maker-checker for approve and reject; a line's
 * direction must fit the reason's direction; stock is taken out of any batch but put only into an ACTIVE batch that has
 * not expired; a balance never goes below zero (checked when written and again when approved); one branch per
 * adjustment (the branch of its batches); at most {@code meno.inventory.adjustment-max-lines} lines, one per batch.
 * The number comes from the branch's "ADJ" number series for the financial year of the day it is written, so that
 * series must be set up on /admin/number-series first (409 TENANCY_NUMBER_SERIES_MISSING otherwise).
 */
@Service
public class StockAdjustmentService {

    /** The document type of the number series (a code in the platform {@code document_type} list, V202612051200). */
    static final String DOC_TYPE = "ADJ";
    static final String SOURCE_TYPE = "STOCK_ADJUSTMENT";
    static final String MOVEMENT_TYPE = "ADJUSTMENT";
    private static final int NOTE_MIN = 3;
    private static final int NOTE_MAX = 200;

    private final StockAdjustmentRepository adjustments;
    private final StockAdjustmentLineRepository adjustmentLines;
    private final StockAdjustmentQueries store;
    private final StockLedger ledger;
    private final InventoryLimitsProperties limits;
    private final NumberSeriesFacade numberSeries;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Clock clock;
    private final ApprovalGate approvals;
    private final DamagedStockLedger damaged;
    private final StockAdjustmentMapper mapper;

    StockAdjustmentService(StockAdjustmentRepository adjustments, StockAdjustmentLineRepository adjustmentLines,
            StockAdjustmentQueries store, StockLedger ledger, InventoryLimitsProperties limits,
            NumberSeriesFacade numberSeries, AuditRecorder audit, AuditPeople people,
            Clock clock, ApprovalGate approvals, DamagedStockLedger damaged, StockAdjustmentMapper mapper) {
        this.mapper = mapper;
        this.damaged = damaged;
        this.approvals = approvals;
        this.adjustments = adjustments;
        this.adjustmentLines = adjustmentLines;
        this.store = store;
        this.ledger = ledger;
        this.limits = limits;
        this.numberSeries = numberSeries;
        this.audit = audit;
        this.people = people;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ views

    /** What was written, and whether it was a replay of an earlier request with the same Idempotency-Key. */
    public record Created(StockAdjustmentResponse adjustment, boolean replayed) {
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public StockAdjustmentPageResponse list(AdjustmentStatusFilter status, UUID branchId, String q, LocalDate from, LocalDate to,
            int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = search(q);
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_DATE_RANGE_INVALID",
                    "The 'from' date must not be after the 'to' date.");
        }
        if (branchId != null && !store.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        StockAdjustmentQueries.Page rows = store.page(tenantId, status == null ? null : status.name(), branchId,
                search, from == null ? null : StockRules.startOfDay(from),
                to == null ? null : StockRules.startOfDay(to.plusDays(1)),
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        Map<UUID, String> names = people.names(tenantId);
        return new StockAdjustmentPageResponse(rows.rows().stream().map(h -> mapper.toSummary(h, names.get(h.createdBy()))).toList(), page, size,
                rows.total(), (int) ((rows.total() + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public StockAdjustmentResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return view(tenantId, id);
    }

    // ------------------------------------------------------------------ create

    @Transactional
    public Created create(StockAdjustmentRequest cmd, String idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));

        // Layer 3 checks that need no stock state first, so a bad request is refused the same way every time.
        String note = tidyNote(cmd.note(), "note");
        List<ParsedLine> parsed = parseLines(cmd.lines());
        String requestHash = AdjustmentRules.requestHash(cmd.reasonCode(), note,
                parsed.stream().map(l -> l.batchId() + ":" + l.qtyChange().toPlainString()).toList());

        if (idempotencyKey != null) {
            adjustments.lockKey(tenantId + ":" + userId + ":" + idempotencyKey);
            Optional<StockAdjustment> earlier = adjustments.findByTenantIdAndCreatedByAndIdempotencyKey(tenantId, userId, idempotencyKey);
            if (earlier.isPresent()) {
                if (!requestHash.equals(earlier.get().getRequestHash())) {
                    throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_IDEMPOTENCY_KEY_REUSED",
                            "This Idempotency-Key was already used for a different adjustment.");
                }
                return new Created(view(tenantId, earlier.get().getId()), true); // the original, never a second document
            }
        }

        Reason reason = store.activeReason(cmd.reasonCode()).orElseThrow(() -> new MarunthagamException(
                ErrorKind.RULE_VIOLATION, "INVENTORY_ADJUSTMENT_REASON_UNKNOWN",
                "Choose a reason from the list."));
        Map<UUID, BatchInfo> batches = store.batchInfo(tenantId, parsed.stream().map(ParsedLine::batchId).toList())
                .stream().collect(Collectors.toMap(BatchInfo::id, b -> b));
        // Another tenant's batch is "not found", never "forbidden".
        if (batches.size() != parsed.size()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BATCH_NOT_FOUND",
                    "One of the batches doesn't exist.");
        }
        Set<UUID> branchIds = batches.values().stream().map(BatchInfo::branchId).collect(Collectors.toSet());
        if (branchIds.size() != 1) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_ADJUSTMENT_MIXED_BRANCHES",
                    "All the batches of one adjustment must be in the same branch.");
        }
        UUID branchId = branchIds.iterator().next();
        LocalDate today = StockRules.today(clock);
        for (ParsedLine l : parsed) {
            BatchInfo b = batches.get(l.batchId());
            checkLine(reason, l.qtyChange(), b.status(), b.expiryDate(), today, b.batchNo());
            if (AdjustmentRules.balanceAfter(b.qty(), l.qtyChange()).isEmpty()) {
                throw negative(b.batchNo()); // early feedback; checked again, with locks, when approved
            }
        }

        UUID fyId = store.openFinancialYear(tenantId, branchId, today).orElseThrow(() -> new MarunthagamException(
                ErrorKind.CONFLICT, "INVENTORY_FINANCIAL_YEAR_NOT_OPEN",
                "There is no open financial year for today. Set one up first."));
        // Same transaction as the insert below: a failed adjustment gives its number back (no gaps).
        String docNo = numberSeries.next(branchId, DOC_TYPE, fyId, null).number();
        Instant now = clock.instant();
        UUID id = adjustments.save(new StockAdjustment(tenantId, branchId, fyId, docNo, reason.code(), note, idempotencyKey,
                idempotencyKey == null ? null : requestHash, userId, now)).getId();
        List<StockAdjustmentLine> lines = new ArrayList<>();
        for (ParsedLine l : parsed) {
            BatchInfo b = batches.get(l.batchId());
            lines.add(new StockAdjustmentLine(tenantId, branchId, id, lines.size() + 1, b.id(), b.itemId(), b.itemCode(),
                    b.itemName(), b.batchNo(), l.qtyChange(), userId, now));
        }
        adjustmentLines.saveAll(lines);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("docNo", docNo);
        after.put("status", AdjustmentStatus.PENDING_APPROVAL.name());
        after.put("branchId", branchId);
        after.put("reason", reason.code());
        after.put("note", note);
        after.put("lines", parsed.stream().map(l -> Map.of("batchId", l.batchId(),
                "qtyChange", StockRules.text(l.qtyChange()))).toList());
        // PLT-19: the same waiting adjustment shows in the approval inbox, which decides it exactly as the adjustment page does. Asked before this transaction's first audit entry: the request is made in its
        // own transaction and the audit log is a chain, so it would otherwise wait for this one.
        BigDecimal units = parsed.stream().map(l -> l.qtyChange().abs()).reduce(BigDecimal.ZERO, BigDecimal::add);
        approvals.request("STOCK_ADJUSTMENT", id, docNo, branchId, units, "Stock adjustment " + docNo + ": " + reason.label() + ", " + parsed.size() + (parsed.size() == 1 ? " batch" : " batches") + ", "
                + StockRules.text(units) + " units", userId);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_ADJUSTMENT, id,
                "Recorded stock adjustment " + docNo + " (" + parsed.size() + " lines), waiting for approval")
                .after(after));
        return new Created(view(tenantId, id), false);
    }

    // ------------------------------------------------------------------ approve, reject, cancel

    /**
     * A different person approves: the ledger and balances move in this one transaction, or nothing does. 409
     * INVENTORY_NEGATIVE_NOT_ALLOWED when stock changed since it was written and a decrease no longer fits.
     */
    @Transactional
    public StockAdjustmentResponse approve(UUID id, long version, String decisionNote) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        String note = optionalNote(decisionNote, "decisionNote");
        StockAdjustment h = lockPending(tenantId, id, version);
        if (userId.equals(h.getCreatedBy())) {
            throw selfDecision("approve");
        }
        List<StockAdjustmentLine> lines = adjustmentLines.findByTenantIdAndAdjustmentIdOrderByLineNo(tenantId, id);
        Instant now = clock.instant();
        LocalDate today = StockRules.today(clock);
        // Every balance is locked first, in batch id order, so two approvals can't wait for each other.
        Map<UUID, LockedBatch> locked = ledger.lockAt(tenantId, h.getBranchId(), lines.stream().map(StockAdjustmentLine::getBatchId),
                userId, now);
        Reason reason = store.activeReason(h.getReasonCode()).orElse(null); // retired since: the decision still stands
        Posting posting = new Posting(tenantId, h.getBranchId(), MOVEMENT_TYPE, SOURCE_TYPE, id, userId, now);
        List<Map<String, Object>> applied = new ArrayList<>();
        for (StockAdjustmentLine l : lines) {
            LockedBatch b = locked.get(l.getBatchId());
            if (l.getQtyChange().signum() > 0
                    && !AdjustmentRules.increaseAllowed(b.status(), b.expiryDate(), today)) {
                throw increaseNotAllowed(b.batchNo());
            }
            BigDecimal after = AdjustmentRules.balanceAfter(b.qty(), l.getQtyChange())
                    .orElseThrow(() -> negative(b.batchNo()));
            if (!ledger.change(posting, l.getBatchId(), l.getQtyChange(), l.getId())) {
                throw negative(b.batchNo());
            }
            l.applied(b.qty(), after, userId, now);
            applied.add(Map.of("batchId", l.getBatchId(), "before", StockRules.text(b.qty()),
                    "change", StockRules.text(l.getQtyChange()), "after", StockRules.text(after)));
        }
        if (DamagedStockService.DAMAGE_REASON.equals(h.getReasonCode())) {
            damaged.writtenOff(tenantId, h.getBranchId(), id, lines.stream().filter(l -> l.getQtyChange().signum() < 0)
                    .map(l -> new DamagedStock.Line(l.getId(), l.getBatchId(), l.getQtyChange().negate())).toList(), userId);
        }
        adjustmentLines.saveAllAndFlush(lines); // the database lets a line change only while its adjustment is pending
        h.decide(AdjustmentStatus.APPROVED, note, userId, now);
        Map<String, Object> before = Map.of("status", AdjustmentStatus.PENDING_APPROVAL.name());
        Map<String, Object> afterValues = new LinkedHashMap<>();
        afterValues.put("status", AdjustmentStatus.APPROVED.name());
        afterValues.put("lines", applied);
        audit.record(AuditEvent.of(AuditAction.APPROVE, AuditEntity.STOCK_ADJUSTMENT, id,
                "Approved stock adjustment " + h.getDocNo() + (reason == null ? "" : " (" + reason.label() + ")"))
                .before(before).after(afterValues));
        approvals.resolve("STOCK_ADJUSTMENT", id, "APPROVED", userId, note);
        return view(tenantId, id);
    }

    /** A different person rejects it; the stock is not touched. A reason (3 to 200 characters) is required. */
    @Transactional
    public StockAdjustmentResponse reject(UUID id, long version, String decisionNote) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        String note = tidyNote(decisionNote, "decisionNote");
        StockAdjustment h = lockPending(tenantId, id, version);
        if (userId.equals(h.getCreatedBy())) {
            throw selfDecision("reject");
        }
        h.decide(AdjustmentStatus.REJECTED, note, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.REJECT, AuditEntity.STOCK_ADJUSTMENT, id,
                "Rejected stock adjustment " + h.getDocNo())
                .before(Map.of("status", AdjustmentStatus.PENDING_APPROVAL.name()))
                .after(Map.of("status", AdjustmentStatus.REJECTED.name(), "decisionNote", note)));
        approvals.resolve("STOCK_ADJUSTMENT", id, "REJECTED", userId, note);
        return view(tenantId, id);
    }

    /** Only the person who wrote it cancels it, and only while it is pending. */
    @Transactional
    public StockAdjustmentResponse cancel(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        StockAdjustment h = adjustments.findForUpdate(tenantId, id).orElseThrow(StockAdjustmentService::notFound);
        if (!userId.equals(h.getCreatedBy())) {
            throw new MarunthagamException(ErrorKind.FORBIDDEN, "INVENTORY_ADJUSTMENT_CREATOR_ONLY",
                    "Only the person who wrote this adjustment can cancel it.");
        }
        checkPending(h, version);
        h.decide(AdjustmentStatus.CANCELLED, null, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.STOCK_ADJUSTMENT, id,
                "Cancelled stock adjustment " + h.getDocNo())
                .before(Map.of("status", AdjustmentStatus.PENDING_APPROVAL.name()))
                .after(Map.of("status", AdjustmentStatus.CANCELLED.name())));
        approvals.resolve("STOCK_ADJUSTMENT", id, "CANCELLED", userId, null);
        return view(tenantId, id);
    }

    // ------------------------------------------------------------------ helpers

    private StockAdjustment lockPending(UUID tenantId, UUID id, long version) {
        StockAdjustment h = adjustments.findForUpdate(tenantId, id).orElseThrow(StockAdjustmentService::notFound);
        checkPending(h, version);
        return h;
    }

    private static void checkPending(StockAdjustment h, long version) {
        if (h.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!h.isPending()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_ADJUSTMENT_NOT_PENDING",
                    "This adjustment has already been decided.");
        }
    }

    /** One line already checked for shape: a batch once, a non-zero quantity with at most 4 decimals. */
    private record ParsedLine(UUID batchId, BigDecimal qtyChange) {
    }

    private List<ParsedLine> parseLines(List<StockAdjustmentLineRequest> lines) {
        List<Map<String, String>> errors = new ArrayList<>();
        if (lines == null || lines.isEmpty()) {
            errors.add(fieldError("lines", "NOT_EMPTY", "Add at least one line."));
        } else if (lines.size() > limits.adjustmentMaxLines()) {
            errors.add(fieldError("lines", "SIZE", "An adjustment can have at most " + limits.adjustmentMaxLines()
                    + " lines."));
        }
        List<ParsedLine> parsed = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        if (errors.isEmpty()) {
            for (int i = 0; i < lines.size(); i++) {
                StockAdjustmentLineRequest l = lines.get(i);
                Optional<BigDecimal> qty = AdjustmentRules.parseQty(l.qtyChange());
                if (qty.isEmpty()) {
                    errors.add(fieldError("lines[" + i + "].qtyChange", "PATTERN",
                            "Use a number with up to 4 decimals, like -3 or 12.5."));
                } else if (qty.get().signum() == 0) {
                    errors.add(fieldError("lines[" + i + "].qtyChange", "NON_ZERO", "The change cannot be zero."));
                } else if (!seen.add(l.batchId())) {
                    throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_ADJUSTMENT_DUPLICATE_BATCH",
                            "Each batch can appear on one line only.");
                } else {
                    parsed.add(new ParsedLine(l.batchId(), qty.get()));
                }
            }
        }
        if (!errors.isEmpty()) {
            throw validation(errors);
        }
        return parsed;
    }

    private static void checkLine(Reason reason, BigDecimal change, String batchStatus, LocalDate expiry,
            LocalDate today, String batchNo) {
        if (!AdjustmentRules.directionAllows(reason.direction(), change)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_ADJUSTMENT_DIRECTION_MISMATCH",
                    "The reason \"" + reason.label() + "\" does not allow "
                            + (change.signum() > 0 ? "adding" : "removing") + " stock (batch " + batchNo + ").");
        }
        if (change.signum() > 0 && !AdjustmentRules.increaseAllowed(batchStatus, expiry, today)) {
            throw increaseNotAllowed(batchNo);
        }
    }

    private static MarunthagamException increaseNotAllowed(String batchNo) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_ADJUSTMENT_INCREASE_NOT_ALLOWED",
                "Stock can only be added to an active batch that has not expired (batch " + batchNo + ").")
                .setProperty("batchNo", batchNo);
    }

    private static MarunthagamException negative(String batchNo) {
        return new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_NEGATIVE_NOT_ALLOWED",
                "Batch " + batchNo + " does not have that much stock.").setProperty("batchNo", batchNo);
    }

    private static MarunthagamException selfDecision(String verb) {
        return new MarunthagamException(ErrorKind.FORBIDDEN, "INVENTORY_ADJUSTMENT_SELF_APPROVAL",
                "A different person must " + verb + " an adjustment you wrote.");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_ADJUSTMENT_NOT_FOUND",
                "This adjustment doesn't exist.");
    }

    /** A note is 3 to 200 characters after trimming and collapsing spaces: the same limits as the database. */
    private static String tidyNote(String text, String field) {
        String note = AdjustmentRules.tidy(text);
        if (note.length() < NOTE_MIN || note.length() > NOTE_MAX) {
            throw validation(List.of(fieldError(field, "SIZE",
                    "Write " + NOTE_MIN + " to " + NOTE_MAX + " characters.")));
        }
        return note;
    }

    private static String optionalNote(String text, String field) {
        return text == null || text.isBlank() ? null : tidyNote(text, field);
    }

    private static Map<String, String> fieldError(String field, String code, String message) {
        return Map.of("field", field, "code", code, "message", message);
    }

    /** The same Problem Details shape as Bean Validation failures: COMMON_VALIDATION_FAILED with errors[]. */
    private static MarunthagamException validation(List<Map<String, String>> errors) {
        return new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED",
                "Some request values are not valid.").setProperty("errors", errors);
    }

    private static String search(String q) {
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            return null;
        }
        if (search != null && search.length() < StockService.MIN_SEARCH) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_SEARCH_TOO_SHORT",
                    "Type at least " + StockService.MIN_SEARCH + " letters to search.");
        }
        return search;
    }

    private StockAdjustmentResponse view(UUID tenantId, UUID id) {
        Header h = store.find(tenantId, id).orElseThrow(StockAdjustmentService::notFound);
        Map<UUID, String> names = people.names(tenantId);
        return mapper.toDetail(h, names.get(h.createdBy()), h.decidedBy() == null ? null : names.get(h.decidedBy()),
                store.lines(tenantId, id).stream().map(mapper::toLine).toList());
    }
}

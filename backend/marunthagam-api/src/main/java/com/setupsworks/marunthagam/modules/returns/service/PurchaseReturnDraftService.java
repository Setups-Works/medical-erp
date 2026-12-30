package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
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
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup;
import com.setupsworks.marunthagam.modules.inventory.api.DamagedStock;
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup.BatchRef;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnRules;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnStore;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnWriteStore;
import com.setupsworks.marunthagam.modules.returns.service.PurchaseReturnService.ReturnDetail;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes and cancels draft purchase returns (RET-03). A draft is a record only: no stock leaves, nothing is posted and
 * no debit note or GST exists.
 *
 * <p>⚠ Rules set here, Prakalya to confirm: one branch and an active supplier; every line is a batch of that branch,
 * once per return, for no more than the batch has on hand now (drafts reserve nothing); batches carry no supplier, so
 * any batch of the branch may be picked, expired ones included; no purchase invoice is named (none can be entered yet);
 * the return date is today; only a draft can be cancelled.
 */
@Service
public class PurchaseReturnDraftService {

    public static final String MANAGE = "returns.purchase.manage";
    static final String DOC_TYPE = "PR";

    private final PurchaseReturnWriteStore writes;
    private final PurchaseReturnStore store;
    private final PurchaseReturnService reads;
    private final ReturnBranches branches;
    private final SupplierLookup suppliers;
    private final BatchLookup batches;
    private final DamagedStock damaged;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final PurchaseReturnProperties properties;
    private final Clock clock;

    PurchaseReturnDraftService(PurchaseReturnWriteStore writes, PurchaseReturnStore store,
            PurchaseReturnService reads, ReturnBranches branches, SupplierLookup suppliers, BatchLookup batches, DamagedStock damaged,
            BranchFiscalYear years, NumberSeriesFacade numbers, PermissionChecker permissions, AuditRecorder audit,
            PurchaseReturnProperties properties, Clock clock) {
        this.writes = writes;
        this.store = store;
        this.reads = reads;
        this.branches = branches;
        this.suppliers = suppliers;
        this.batches = batches;
        this.damaged = damaged;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    public record NewLine(UUID batchId, String qty, String rate) {
    }

    public record NewReturn(UUID supplierId, UUID branchId, String reason, String notes, List<NewLine> lines, boolean fromDamaged) {
    }

    public record Created(ReturnDetail purchaseReturn, boolean replayed) {
    }

    private record Checked(UUID batchId, BigDecimal qty, BigDecimal rate) {
    }

    @Transactional
    public Created create(NewReturn cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            UUID earlier = writes.idByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        LocalDate today = LocalDate.now(clock);
        String reason = reason(cmd.reason());
        List<Checked> lines = checkLines(cmd.lines());
        String notes = notes(cmd.notes());
        SupplierRef supplier = suppliers.find(tenantId, cmd.supplierId()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!supplier.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_SUPPLIER_INACTIVE",
                    supplier.name() + " is not active, so you can't return goods to them.");
        }
        UUID branchId = branches.choose(tenantId, cmd.branchId());
        List<PurchaseReturnWriteStore.NewLine> rows = onBatches(tenantId, branchId, lines, cmd.fromDamaged());
        UUID fyId = years.on(branchId, today).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY,
                "RETURNS_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        BigDecimal total = rows.stream().map(PurchaseReturnWriteStore.NewLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        UUID id;
        try {
            id = writes.insert(new PurchaseReturnWriteStore.NewReturn(tenantId, branchId, fyId, docNo, today,
                    supplier.id(), reason, notes, total, cmd.fromDamaged(), idempotencyKey, userId, clock.instant()), rows);
        } catch (DuplicateKeyException e) {
            // The same key arrived twice at the same moment: the unique index let one through, return that one.
            UUID earlier = idempotencyKey == null ? null
                    : writes.idByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return replay(tenantId, earlier, cmd);
        }
        ReturnDetail created = reads.read(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PURCHASE_RETURN, id,
                "Draft purchase return " + docNo + " to " + supplier.name()).after(snapshot(created)));
        return new Created(created, false);
    }

    @Transactional
    public ReturnDetail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (!writes.lock(tenantId, id)) {
            throw PurchaseReturnService.notFound();
        }
        ReturnDetail before = reads.read(tenantId, id);
        if (Versions.fromIfMatch(ifMatch) != before.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!"DRAFT".equals(before.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_NOT_CANCELLABLE",
                    "Only a draft return can be cancelled.");
        }
        String reason = PurchaseReturnRules.clean(reasonText);
        if (reason == null || reason.length() > PurchaseReturnRules.CANCEL_REASON_MAX) {
            throw field(HttpStatus.BAD_REQUEST, "RETURNS_CANCEL_REASON_INVALID",
                    "Say why, in up to " + PurchaseReturnRules.CANCEL_REASON_MAX + " characters.", "reason");
        }
        writes.cancel(tenantId, id, reason, TenantContext.userId().orElse(null), clock.instant());
        ReturnDetail after = reads.read(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_RETURN, id,
                "Cancelled draft purchase return " + after.docNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    private Created replay(UUID tenantId, UUID earlierId, NewReturn cmd) {
        ReturnDetail earlier = reads.read(tenantId, earlierId);
        if (!earlier.supplier().id().equals(cmd.supplierId()) || cmd.lines() == null
                || earlier.lines().size() != cmd.lines().size()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different purchase return.");
        }
        return new Created(earlier, true);
    }

    private String reason(String text) {
        String wanted = text == null ? "" : text.trim();
        return store.reasons().stream().map(PurchaseReturnStore.Reason::code).filter(c -> c.equalsIgnoreCase(wanted))
                .findFirst().orElseThrow(() -> field(HttpStatus.BAD_REQUEST, "RETURNS_REASON_INVALID",
                        "Choose a reason from the list.", "reason"));
    }

    private List<Checked> checkLines(List<NewLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw field(HttpStatus.BAD_REQUEST, "RETURNS_LINES_REQUIRED", "Add at least one batch to the return.",
                    "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw field(HttpStatus.BAD_REQUEST, "RETURNS_TOO_MANY_LINES", "A return can have at most "
                    + properties.maxLines() + " lines. Split it into two returns.", "lines");
        }
        Set<UUID> seen = new HashSet<>();
        List<Checked> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            String path = "lines[" + i + "]";
            if (l == null || l.batchId() == null) {
                throw field(HttpStatus.BAD_REQUEST, "RETURNS_BATCH_REQUIRED", "Choose the batch.", path + ".batchId");
            }
            if (!seen.add(l.batchId())) {
                throw field(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_DUPLICATE_BATCH",
                        "This batch is already on the return. Add its quantity to that line instead.",
                        path + ".batchId");
            }
            out.add(new Checked(l.batchId(), PurchaseReturnRules.qty(l.qty(), path + ".qty"),
                    PurchaseReturnRules.rate(l.rate(), path + ".rate")));
        }
        return out;
    }

    private static String notes(String text) {
        String t = PurchaseReturnRules.clean(text);
        if (t != null && t.length() > PurchaseReturnRules.NOTES_MAX) {
            throw field(HttpStatus.BAD_REQUEST, "RETURNS_NOTES_INVALID",
                    "Notes can be up to " + PurchaseReturnRules.NOTES_MAX + " characters.", "notes");
        }
        return t;
    }

    private List<PurchaseReturnWriteStore.NewLine> onBatches(UUID tenantId, UUID branchId, List<Checked> lines, boolean fromDamaged) {
        Map<UUID, BatchRef> found = batches.find(tenantId, lines.stream().map(Checked::batchId).toList()).stream()
                .collect(Collectors.toMap(BatchRef::id, Function.identity()));
        Map<UUID, BigDecimal> inDamaged = fromDamaged ? damaged.onHand(tenantId, found.keySet()) : Map.of();
        List<PurchaseReturnWriteStore.NewLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Checked l = lines.get(i);
            String path = "lines[" + i + "]";
            BatchRef b = found.get(l.batchId());
            if (b == null) {
                throw field(HttpStatus.NOT_FOUND, "RETURNS_BATCH_NOT_FOUND", "This batch doesn't exist.",
                        path + ".batchId");
            }
            if (!b.branchId().equals(branchId)) {
                throw field(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_BATCH_OTHER_BRANCH",
                        "Batch " + b.batchNo() + " is in a different branch.", path + ".batchId");
            }
            BigDecimal most = fromDamaged ? inDamaged.getOrDefault(b.id(), BigDecimal.ZERO) : b.onHandQty();
            if (l.qty().compareTo(most) > 0) {
                throw field(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_QTY_EXCEEDS_STOCK",
                        "Batch " + b.batchNo() + " has only " + most.stripTrailingZeros().toPlainString()
                                + (fromDamaged ? " in damaged stock." : " in stock."), path + ".qty");
            }
            out.add(new PurchaseReturnWriteStore.NewLine(b.itemId(), b.id(), l.qty(), l.rate(),
                    PurchaseReturnRules.amount(l.qty(), l.rate())));
        }
        return out;
    }

    private static MarunthagamException field(HttpStatus status, String code, String message, String path) {
        return new MarunthagamException(status, code, message).setProperty("field", path);
    }

    private static Map<String, Object> snapshot(ReturnDetail r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", r.docNo());
        m.put("status", r.status());
        m.put("supplier", r.supplier().name());
        m.put("reason", r.reason());
        m.put("total", r.grandTotal());
        m.put("lines", r.lines().stream().map(l -> l.batchNo() + " x " + l.qty() + " @ " + l.rate()).toList());
        if (r.cancelReason() != null) {
            m.put("cancelReason", r.cancelReason());
        }
        return m;
    }
}

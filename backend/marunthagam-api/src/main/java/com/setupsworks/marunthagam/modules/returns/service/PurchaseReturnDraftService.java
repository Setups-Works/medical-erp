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

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup;
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup.BatchRef;
import com.setupsworks.marunthagam.modules.inventory.api.DamagedStock;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturn;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnStatus;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnBatch;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnItem;
import com.setupsworks.marunthagam.modules.returns.dto.request.PurchaseReturnCreateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.PurchaseReturnLineRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnCreatedResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnBatchRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnItemRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPartyRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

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

    static final String DOC_TYPE = "PR";

    private final PurchaseReturnRepository returns;
    private final ReturnItemRepository items;
    private final ReturnBatchRepository goods;
    private final ReturnPartyRepository parties;
    private final ReturnPlaceRepository places;
    private final LookupLists lookups;
    private final PurchaseReturnService reads;
    private final ReturnBranches branches;
    private final SupplierLookup suppliers;
    private final BatchLookup batches;
    private final DamagedStock damaged;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final AuditRecorder audit;
    private final PurchaseReturnProperties properties;
    private final Clock clock;

    PurchaseReturnDraftService(PurchaseReturnRepository returns, ReturnItemRepository items,
            ReturnBatchRepository goods, ReturnPartyRepository parties, ReturnPlaceRepository places, LookupLists lookups,
            PurchaseReturnService reads, ReturnBranches branches, SupplierLookup suppliers, BatchLookup batches,
            DamagedStock damaged,
            BranchFiscalYear years, NumberSeriesFacade numbers, AuditRecorder audit,
            PurchaseReturnProperties properties, Clock clock) {
        this.returns = returns;
        this.items = items;
        this.goods = goods;
        this.parties = parties;
        this.places = places;
        this.lookups = lookups;
        this.reads = reads;
        this.branches = branches;
        this.suppliers = suppliers;
        this.batches = batches;
        this.damaged = damaged;
        this.years = years;
        this.numbers = numbers;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    private record Checked(UUID batchId, BigDecimal qty, BigDecimal rate) {
    }

    @Transactional
    public PurchaseReturnCreatedResponse create(PurchaseReturnCreateRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            returns.lock("purchase-return:" + tenantId + ":" + idempotencyKey);
            PurchaseReturn earlier = returns.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, cmd);
            }
        }
        LocalDate today = LocalDate.now(clock);
        String reason = reason(cmd.reason());
        List<Checked> lines = checkLines(cmd.lines());
        String notes = notes(cmd.notes());
        SupplierRef supplier = suppliers.find(tenantId, cmd.supplierId()).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!supplier.active()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_SUPPLIER_INACTIVE",
                    supplier.name() + " is not active, so you can't return goods to them.");
        }
        UUID branchId = branches.choose(tenantId, cmd.branchId());
        boolean fromDamaged = Boolean.TRUE.equals(cmd.fromDamaged());
        List<PurchaseReturn.LineContent> rows = onBatches(tenantId, branchId, lines, fromDamaged);
        UUID fyId = years.on(branchId, today).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION,
                "RETURNS_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        PurchaseReturn draft = new PurchaseReturn(tenantId, new PurchaseReturn.Header(places.getReferenceById(branchId),
                fyId, docNo, today, parties.getReferenceById(supplier.id())),
                new PurchaseReturn.Content(reason, notes, fromDamaged, rows), idempotencyKey, userId, clock.instant());
        returns.saveAndFlush(draft);
        PurchaseReturnDetailResponse created = reads.detail(draft);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PURCHASE_RETURN, draft.getId(),
                "Draft purchase return " + docNo + " to " + supplier.name()).after(snapshot(created)));
        return new PurchaseReturnCreatedResponse(created, false);
    }

    @Transactional
    public PurchaseReturnDetailResponse cancel(UUID id, String reasonText, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseReturn goodsBack = returns.findForUpdate(tenantId, id).orElseThrow(PurchaseReturnService::notFound);
        if (version != goodsBack.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (goodsBack.getStatus() != PurchaseReturnStatus.DRAFT) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_NOT_CANCELLABLE",
                    "Only a draft return can be cancelled.");
        }
        String reason = PurchaseReturnRules.clean(reasonText);
        if (reason == null || reason.length() > PurchaseReturnRules.CANCEL_REASON_MAX) {
            throw field(ErrorKind.INVALID, "RETURNS_CANCEL_REASON_INVALID",
                    "Say why, in up to " + PurchaseReturnRules.CANCEL_REASON_MAX + " characters.", "reason");
        }
        returns.findWithLines(tenantId, id); // reads the lines and names into the locked return
        PurchaseReturnDetailResponse before = reads.detail(goodsBack);
        goodsBack.cancel(reason, TenantContext.userId().orElse(null), clock.instant());
        returns.flush();
        PurchaseReturnDetailResponse after = reads.detail(goodsBack);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_RETURN, id,
                "Cancelled draft purchase return " + after.docNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    private PurchaseReturnCreatedResponse replay(PurchaseReturn earlier, PurchaseReturnCreateRequest cmd) {
        if (!earlier.getParty().getId().equals(cmd.supplierId()) || cmd.lines() == null
                || earlier.getLines().size() != cmd.lines().size()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different purchase return.");
        }
        return new PurchaseReturnCreatedResponse(reads.detail(earlier), true);
    }

    private String reason(String text) {
        String wanted = text == null ? "" : text.trim();
        return lookups.options(PurchaseReturnService.REASONS).stream().map(LookupLists.LookupItem::code).filter(c -> c.equalsIgnoreCase(wanted))
                .findFirst().orElseThrow(() -> field(ErrorKind.INVALID, "RETURNS_REASON_INVALID",
                        "Choose a reason from the list.", "reason"));
    }

    private List<Checked> checkLines(List<PurchaseReturnLineRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            throw field(ErrorKind.INVALID, "RETURNS_LINES_REQUIRED", "Add at least one batch to the return.",
                    "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw field(ErrorKind.INVALID, "RETURNS_TOO_MANY_LINES", "A return can have at most "
                    + properties.maxLines() + " lines. Split it into two returns.", "lines");
        }
        Set<UUID> seen = new HashSet<>();
        List<Checked> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            PurchaseReturnLineRequest l = lines.get(i);
            String path = "lines[" + i + "]";
            if (l == null || l.batchId() == null) {
                throw field(ErrorKind.INVALID, "RETURNS_BATCH_REQUIRED", "Choose the batch.", path + ".batchId");
            }
            if (!seen.add(l.batchId())) {
                throw field(ErrorKind.RULE_VIOLATION, "RETURNS_DUPLICATE_BATCH",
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
            throw field(ErrorKind.INVALID, "RETURNS_NOTES_INVALID",
                    "Notes can be up to " + PurchaseReturnRules.NOTES_MAX + " characters.", "notes");
        }
        return t;
    }

    private List<PurchaseReturn.LineContent> onBatches(UUID tenantId, UUID branchId, List<Checked> lines,
            boolean fromDamaged) {
        Map<UUID, BatchRef> found = batches.find(tenantId, lines.stream().map(Checked::batchId).toList()).stream()
                .collect(Collectors.toMap(BatchRef::id, Function.identity()));
        Map<UUID, BigDecimal> inDamaged = fromDamaged ? damaged.onHand(tenantId, found.keySet()) : Map.of();
        Map<UUID, ReturnBatch> batchById = goods.findByTenantIdAndIdIn(tenantId, found.keySet()).stream()
                .collect(Collectors.toMap(ReturnBatch::getId, Function.identity()));
        Map<UUID, ReturnItem> itemById = items.findByTenantIdAndIdIn(tenantId,
                found.values().stream().map(BatchRef::itemId).distinct().toList()).stream()
                .collect(Collectors.toMap(ReturnItem::getId, Function.identity()));
        List<PurchaseReturn.LineContent> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Checked l = lines.get(i);
            String path = "lines[" + i + "]";
            BatchRef b = found.get(l.batchId());
            if (b == null) {
                throw field(ErrorKind.NOT_FOUND, "RETURNS_BATCH_NOT_FOUND", "This batch doesn't exist.",
                        path + ".batchId");
            }
            if (!b.branchId().equals(branchId)) {
                throw field(ErrorKind.RULE_VIOLATION, "RETURNS_BATCH_OTHER_BRANCH",
                        "Batch " + b.batchNo() + " is in a different branch.", path + ".batchId");
            }
            BigDecimal most = fromDamaged ? inDamaged.getOrDefault(b.id(), BigDecimal.ZERO) : b.onHandQty();
            if (l.qty().compareTo(most) > 0) {
                throw field(ErrorKind.RULE_VIOLATION, "RETURNS_QTY_EXCEEDS_STOCK",
                        "Batch " + b.batchNo() + " has only " + most.stripTrailingZeros().toPlainString()
                                + (fromDamaged ? " in damaged stock." : " in stock."), path + ".qty");
            }
            out.add(new PurchaseReturn.LineContent(itemById.get(b.itemId()), batchById.get(b.id()), l.qty(), l.rate(),
                    PurchaseReturnRules.amount(l.qty(), l.rate())));
        }
        return out;
    }

    private static MarunthagamException field(ErrorKind status, String code, String message, String path) {
        return new MarunthagamException(status, code, message).setProperty("field", path);
    }

    private static Map<String, Object> snapshot(PurchaseReturnDetailResponse r) {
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

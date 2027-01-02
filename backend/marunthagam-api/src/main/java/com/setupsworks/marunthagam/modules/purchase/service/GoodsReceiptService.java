package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.Function;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.identity.api.UserBranches;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceipt;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptLine.Batch;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptLine.Content;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptLine;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules.Quantities;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.OrderAllocation;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseSupplier;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptCancelRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptCreateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptFilter;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GoodsReceiptLineRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptLineResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptOptionsResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptOrderResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GoodsReceiptPageResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.GoodsReceiptMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptLineRepository.Totals;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptSpecifications;
import com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseBranchRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseItemRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseSupplierRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Goods received notes (PUR-03): a record of what arrived from a supplier. Reading needs {@code purchase.grn.view};
 * creating and cancelling need {@code purchase.grn.manage}. Tenant from the token only.
 *
 * <p><b>It does not touch stock.</b> There are no batch tables or stock ledger yet, so a GRN creates no batch and no
 * inventory movement; posting and matching to the supplier bill come later. A note can be made for one or more issued
 * purchase orders of the supplier (PUR-19, {@link ReceiptOrders}).
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; the list is also in the module AGENTS.md):
 * <ul>
 * <li>A GRN is DRAFT when created and can only be CANCELLED (with a reason); a cancelled GRN is final. Nothing is
 * deleted; editing a draft is not built.</li>
 * <li>The receipt date is today (injected Clock) and cannot be chosen; the supplier's challan / bill date, when given,
 * is not after it.</li>
 * <li>The supplier must be an active supplier of this tenant; a medicine must be active and not discontinued; at most
 * {@code meno.purchase.grn.max-lines} lines (200).</li>
 * <li>Per line: batch number (1 to 30 characters), expiry date (after the manufacturing date when that is given; a
 * manufacturing date is not in the future), MRP above 0, and the received / free / short / excess / damaged
 * quantities as entered. Something must have arrived (received + free + damaged above 0), damaged is at most
 * received, and a line is short or excess, never both. An already expired batch can be recorded (the line is flagged
 * {@code expired}); posting it into stock will be refused later (PURCHASE_BATCH_EXPIRED).</li>
 * <li>A medicine + batch + expiry appears once per GRN.</li>
 * <li>The GRN belongs to a branch the person works at (the owner works at all). The number is the "GRN" series of that
 * branch and financial year, taken in the same transaction, so a failed create gives it back.</li>
 * <li>Idempotency-Key: the same key again returns the GRN the first call made (200), as long as it is for the same
 * supplier and the same number of lines; otherwise COMMON_IDEMPOTENCY_MISMATCH (422).</li>
 * <li>Listing shows the GRNs of every branch of the tenant (with the branch), not only the person's own.</li>
 * </ul>
 */
@Service
public class GoodsReceiptService {

    /** The number series document type (a platform list row added by V202612031800). */
    static final String DOC_TYPE = "GRN";
    private static final int MIN_SEARCH = 2;
    /** Ties by creation then id (UUIDv7, time-ordered) so pages never overlap. */
    private static final Sort NEWEST = Sort.by(Sort.Order.desc("docDate"), Sort.Order.desc("createdAt"),
            Sort.Order.desc("id"));

    private final GoodsReceiptRepository receipts;
    private final GoodsReceiptLineRepository lineStore;
    private final PurchaseBranchRepository branchRows;
    private final PurchaseSupplierRepository supplierRows;
    private final PurchaseItemRepository itemRows;
    private final GoodsReceiptMapper mapper;
    private final ReceiptOrders orders;
    private final GrnCheckRepository checks;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final UserBranches userBranches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final AuditRecorder audit;
    private final GoodsReceiptProperties properties;
    private final Clock clock;

    GoodsReceiptService(GoodsReceiptRepository receipts, GoodsReceiptLineRepository lineStore,
            PurchaseBranchRepository branchRows, PurchaseSupplierRepository supplierRows,
            PurchaseItemRepository itemRows, GoodsReceiptMapper mapper, ReceiptOrders orders, GrnCheckRepository checks, SupplierLookup suppliers,
            CatalogFacade catalog, BranchDirectory branches, UserBranches userBranches, BranchFiscalYear years, NumberSeriesFacade numbers,
            AuditRecorder audit, GoodsReceiptProperties properties, Clock clock) {
        this.receipts = receipts;
        this.lineStore = lineStore;
        this.branchRows = branchRows;
        this.supplierRows = supplierRows;
        this.itemRows = itemRows;
        this.mapper = mapper;
        this.orders = orders;
        this.checks = checks;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.branches = branches;
        this.userBranches = userBranches;
        this.years = years;
        this.numbers = numbers;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive (quantities as text)

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(GoodsReceiptDetailResponse receipt, boolean replayed) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public GoodsReceiptPageResponse list(GoodsReceiptFilter f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? null : f.q().trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        GoodsReceiptStatus status = f.status() == null || f.status().isBlank() ? null : status(f.status());
        Page<GoodsReceipt> found = receipts.findAll(GoodsReceiptSpecifications.matching(tenantId, status,
                f.supplierId(), f.branchId(), search == null ? null : SearchText.contains(search), f.from(), f.to()),
                Paging.at(page, size).withSort(NEWEST));
        Map<UUID, Totals> totals = lineStore.totals(tenantId, found.map(GoodsReceipt::getId).getContent()).stream()
                .collect(Collectors.toMap(Totals::getReceiptId, Function.identity()));
        return new GoodsReceiptPageResponse(found.map(g -> mapper.toSummary(g, totals.get(g.getId()))).getContent(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public GoodsReceiptDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id));
    }

    @Transactional(readOnly = true)
    public GoodsReceiptOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        return new GoodsReceiptOptionsResponse(
                usableBranches(tenantId).stream()
                        .map(mapper::toBranch).toList(),
                properties.maxLines(), GoodsReceiptRules.NOTES_MAX, GoodsReceiptRules.LINE_NOTES_MAX,
                GoodsReceiptRules.CHALLAN_NO_MAX, GoodsReceiptRules.BATCH_NO_MAX, GoodsReceiptRules.REASON_MAX,
                Arrays.stream(GoodsReceiptStatus.values()).map(Enum::name).toList(), properties.maxOrders());
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(GoodsReceiptCreateRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            receipts.lock("goods_receipt:" + tenantId + ":" + idempotencyKey);
            GoodsReceipt earlier = receipts.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        LocalDate docDate = LocalDate.now(clock);
        List<Content> lines = checkLines(cmd.lines(), docDate);
        String challanNo = challanNo(cmd.challanNo());
        GoodsReceiptRules.checkChallanDate(cmd.challanDate(), docDate);
        String notes = notes(cmd.notes());
        SupplierRef supplier = activeSupplier(tenantId, cmd.supplierId());
        checkItems(cmd.lines(), Set.of());
        UUID branchId = branch(tenantId, cmd.branchId());
        List<OrderAllocation.Share> shares = orders.plan(tenantId,
                orders.chosen(cmd.purchaseOrderIds(), properties.maxOrders()), supplier.id(), branchId, counted(lines));
        UUID fyId = years.on(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                ErrorKind.RULE_VIOLATION, "PURCHASE_GRN_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        GoodsReceipt note = receipts.saveAndFlush(new GoodsReceipt(tenantId,
                branchRows.findByTenantIdAndId(tenantId, branchId).orElseThrow(),
                new GoodsReceipt.Numbers(fyId, docNo, docDate),
                new GoodsReceipt.Content(supplierRow(tenantId, supplier.id()), challanNo, cmd.challanDate(), notes),
                idempotencyKey, userId, clock.instant()));
        UUID id = note.getId();
        orders.record(tenantId, id, shares, saveLines(tenantId, id, lines, userId), userId, clock.instant());
        GoodsReceiptDetailResponse receipt = detail(tenantId, note);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GOODS_RECEIPT, id,
                "Goods received note " + docNo + " from " + supplier.name()).after(snapshot(receipt)));
        return new Created(receipt, false);
    }

    /**
     * Changes a DRAFT note, which is a record only and moved no stock: supplier, challan, notes and lines (replaced). The
     * number, the receipt date, the branch and the purchase orders stay; what the note counted against its orders is
     * worked out again. A note whose check-in is completed is fixed: the goods were put away by those figures.
     */
    @Transactional
    public GoodsReceiptDetailResponse update(UUID id, GoodsReceiptCreateRequest cmd, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        GoodsReceipt receipt = forUpdate(tenantId, id);
        checkVersion(receipt, version);
        if (receipt.getStatus() != GoodsReceiptStatus.DRAFT) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_GRN_NOT_EDITABLE",
                    "This goods received note is cancelled, so it can't be changed.");
        }
        if (checks.existsByTenantIdAndReceiptIdAndStatus(tenantId, id, GrnCheckStatus.COMPLETED)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_GRN_NOT_EDITABLE",
                    "These goods were already checked and put away, so the note can't be changed.");
        }
        branch(tenantId, receipt.getBranch().getId());
        GoodsReceiptDetailResponse before = detail(tenantId, receipt);
        List<Content> lines = checkLines(cmd.lines(), receipt.getDocDate());
        String challanNo = challanNo(cmd.challanNo());
        GoodsReceiptRules.checkChallanDate(cmd.challanDate(), receipt.getDocDate());
        String notes = notes(cmd.notes());
        if (!receipt.getSupplier().getId().equals(cmd.supplierId())) {
            activeSupplier(tenantId, cmd.supplierId());
        }
        checkItems(cmd.lines(), before.lines().stream().map(GoodsReceiptLineResponse::itemId).collect(Collectors.toSet()));
        orders.release(tenantId, id);
        List<OrderAllocation.Share> shares = orders.plan(tenantId,
                before.orders().stream().map(GoodsReceiptOrderResponse::id).collect(Collectors.toCollection(LinkedHashSet::new)),
                cmd.supplierId(), receipt.getBranch().getId(), counted(lines));
        receipt.change(new GoodsReceipt.Content(supplierRow(tenantId, cmd.supplierId()), challanNo, cmd.challanDate(),
                notes), userId, clock.instant());
        lineStore.deleteLines(tenantId, id);
        orders.record(tenantId, id, shares, saveLines(tenantId, id, lines, userId), userId, clock.instant());
        GoodsReceiptDetailResponse after = detail(tenantId, receipt);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GOODS_RECEIPT, id,
                "Changed goods received note " + receipt.getDocNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** DRAFT to CANCELLED, with a reason; the GRN stays on record. {@code version} is the version the screen read. */
    @Transactional
    public GoodsReceiptDetailResponse cancel(UUID id, GoodsReceiptCancelRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        GoodsReceipt receipt = forUpdate(tenantId, id);
        checkVersion(receipt, version);
        if (!receipt.getStatus().canCancel()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_GRN_NOT_CANCELLABLE",
                    "This goods received note is already cancelled.");
        }
        String reason = GoodsReceiptRules.clean(request.reason());
        if (reason == null || reason.length() > GoodsReceiptRules.REASON_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_REASON_INVALID",
                    "Say why you are cancelling, in up to " + GoodsReceiptRules.REASON_MAX + " characters.")
                    .setProperty("field", "reason");
        }
        UUID userId = TenantContext.userId().orElse(null);
        String before = receipt.getStatus().name();
        receipt.cancel(reason, userId, clock.instant());
        receipts.flush();
        GoodsReceiptDetailResponse after = detail(tenantId, receipt);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GOODS_RECEIPT, id,
                "Cancelled goods received note " + receipt.getDocNo()).before(statusSnapshot(before, null))
                .after(statusSnapshot(after.status(), reason)));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private Created replay(UUID tenantId, GoodsReceipt earlier, GoodsReceiptCreateRequest cmd) {
        if (!earlier.getSupplier().getId().equals(cmd.supplierId())
                || lineStore.findLines(tenantId, earlier.getId()).size() != cmd.lines().size()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different goods received note.");
        }
        return new Created(detail(tenantId, earlier), true);
    }

    /** Count, quantity, MRP, date and duplicate checks (no database needed); returns the lines parsed. */
    private List<Content> checkLines(List<GoodsReceiptLineRequest> lines, LocalDate docDate) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_LINES_REQUIRED",
                    "Add at least one medicine to the goods received note.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_TOO_MANY_LINES",
                    "A goods received note can have at most " + properties.maxLines()
                            + " lines. Split it into two notes.").setProperty("field", "lines");
        }
        Set<String> seen = new HashSet<>();
        List<Content> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            GoodsReceiptLineRequest l = lines.get(i);
            String path = "lines[" + i + "]";
            if (l.itemId() == null) {
                throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_ITEM_REQUIRED",
                        "Choose the medicine.").setProperty("field", path + ".itemId");
            }
            String batchNo = GoodsReceiptRules.batchNo(l.batchNo(), path + ".batchNo");
            if (l.expiryDate() == null) {
                throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_EXPIRY_REQUIRED",
                        "Enter the expiry date.").setProperty("field", path + ".expiryDate");
            }
            GoodsReceiptRules.checkDates(l.mfgDate(), l.expiryDate(), docDate, path);
            BigDecimal mrp = GoodsReceiptRules.mrp(l.mrp(), path + ".mrp");
            Quantities q = new Quantities(
                    GoodsReceiptRules.qty(zeroIfNull(l.receivedQty()), path + ".receivedQty"),
                    GoodsReceiptRules.qty(zeroIfNull(l.freeQty()), path + ".freeQty"),
                    GoodsReceiptRules.qty(zeroIfNull(l.shortQty()), path + ".shortQty"),
                    GoodsReceiptRules.qty(zeroIfNull(l.excessQty()), path + ".excessQty"),
                    GoodsReceiptRules.qty(zeroIfNull(l.damagedQty()), path + ".damagedQty"));
            GoodsReceiptRules.checkQuantities(q, path);
            String lineNotes = GoodsReceiptRules.clean(l.notes());
            if (lineNotes != null && lineNotes.length() > GoodsReceiptRules.LINE_NOTES_MAX) {
                throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_NOTES_INVALID",
                        "Notes can be up to " + GoodsReceiptRules.LINE_NOTES_MAX + " characters.")
                        .setProperty("field", path + ".notes");
            }
            if (!seen.add(GoodsReceiptRules.lineKey(l.itemId(), batchNo, l.expiryDate()))) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_GRN_DUPLICATE_BATCH",
                        "This medicine with the same batch and expiry is already on the note. Add its quantities to "
                                + "that line instead.").setProperty("field", path + ".batchNo");
            }
            out.add(new Content(l.itemId(), new Batch(batchNo, l.mfgDate(), l.expiryDate(), mrp), q, lineNotes));
        }
        return out;
    }

    /** Per line (numbered as stored, from 1), what counts against an order. */
    private static List<OrderAllocation.Received> counted(List<Content> lines) {
        List<OrderAllocation.Received> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Content l = lines.get(i);
            out.add(new OrderAllocation.Received(i + 1, l.itemId(),
                    ReceiptOrders.counts(l.quantities().received(), l.quantities().damaged())));
        }
        return out;
    }

    /** A quantity left out means 0 (the screen may leave short / excess / free empty). */
    private static String zeroIfNull(String qty) {
        return qty == null || qty.isBlank() ? "0" : qty;
    }

    private static String challanNo(String text) {
        String t = GoodsReceiptRules.clean(text);
        if (t != null && t.length() > GoodsReceiptRules.CHALLAN_NO_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_CHALLAN_NO_INVALID",
                    "The challan / bill number can be up to " + GoodsReceiptRules.CHALLAN_NO_MAX + " characters.")
                    .setProperty("field", "challanNo");
        }
        return t;
    }

    private static String notes(String text) {
        String t = GoodsReceiptRules.clean(text);
        if (t != null && t.length() > GoodsReceiptRules.NOTES_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_NOTES_INVALID",
                    "Notes can be up to " + GoodsReceiptRules.NOTES_MAX + " characters.").setProperty("field", "notes");
        }
        return t;
    }

    /** {@code already}: medicines on the note before the change stay allowed, even when no longer sold. */
    private void checkItems(List<GoodsReceiptLineRequest> lines, Set<UUID> already) {
        for (int i = 0; i < lines.size(); i++) {
            String field = "lines[" + i + "].itemId";
            ItemRef item = catalog.findItem(lines.get(i).itemId()).orElseThrow(() -> new MarunthagamException(
                    ErrorKind.NOT_FOUND, "PURCHASE_GRN_ITEM_NOT_FOUND", "This medicine doesn't exist.")
                    .setProperty("field", field));
            if (already.contains(item.id())) {
                continue;
            }
            if (!item.active()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_GRN_ITEM_INACTIVE",
                        item.name() + " is not active, so it can't be received.").setProperty("field", field);
            }
            if (item.discontinued()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "CATALOG_ITEM_DISCONTINUED",
                        item.name() + " is discontinued, so it can't be received.").setProperty("field", field);
            }
        }
    }

    private SupplierRef activeSupplier(UUID tenantId, UUID supplierId) {
        SupplierRef s = suppliers.find(tenantId, supplierId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!s.active()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_GRN_SUPPLIER_INACTIVE",
                    s.name() + " is not active, so you can't receive goods from them.");
        }
        return s;
    }

    private List<BranchSummary> usableBranches(UUID tenantId) {
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = userBranches.usable(tenantId, TenantContext.userId().orElse(null),
                all.stream().map(BranchSummary::id).toList());
        return all.stream().filter(b -> usable.contains(b.id())).toList();
    }

    /** The branch asked for when the person works there, else their only branch. */
    private UUID branch(UUID tenantId, UUID wanted) {
        List<BranchSummary> usable = usableBranches(tenantId);
        if (wanted != null) {
            return usable.stream().map(BranchSummary::id).filter(wanted::equals).findFirst().orElseThrow(
                    () -> new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_GRN_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_BRANCH_REQUIRED",
                "Choose the branch the goods arrived at.").setProperty("field", "branchId");
    }

    private GoodsReceipt find(UUID tenantId, UUID id) {
        return receipts.findByTenantIdAndId(tenantId, id).orElseThrow(GoodsReceiptService::notFound);
    }

    private GoodsReceipt forUpdate(UUID tenantId, UUID id) {
        return receipts.findForUpdate(tenantId, id).orElseThrow(GoodsReceiptService::notFound);
    }

    private static MarunthagamException notFound() {
        return PurchaseErrors.notFound("PURCHASE_GRN_NOT_FOUND", "This goods received note doesn't exist.");
    }

    private PurchaseSupplier supplierRow(UUID tenantId, UUID supplierId) {
        return supplierRows.findByTenantIdAndId(tenantId, supplierId).orElseThrow(PurchaseErrors::supplierNotFound);
    }

    /** Numbered from 1 in the order typed. */
    private List<GoodsReceiptLine> saveLines(UUID tenantId, UUID receiptId, List<Content> lines, UUID userId) {
        Map<UUID, PurchaseItem> items = itemRows.findByTenantIdAndIdIn(tenantId,
                lines.stream().map(Content::itemId).distinct().toList()).stream()
                .collect(Collectors.toMap(PurchaseItem::getId, Function.identity()));
        List<GoodsReceiptLine> rows = new ArrayList<>();
        for (Content l : lines) {
            rows.add(new GoodsReceiptLine(tenantId, receiptId, rows.size() + 1, items.get(l.itemId()), l, userId,
                    clock.instant()));
        }
        return lineStore.saveAllAndFlush(rows);
    }

    private static void checkVersion(GoodsReceipt receipt, long version) {
        if (version != receipt.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static GoodsReceiptStatus status(String text) {
        try {
            return GoodsReceiptStatus.valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_STATUS_INVALID",
                    "Status must be one of " + Arrays.stream(GoodsReceiptStatus.values()).map(Enum::name)
                            .collect(Collectors.joining(", ")) + ".").setProperty("field", "status");
        }
    }

    private GoodsReceiptDetailResponse detail(UUID tenantId, GoodsReceipt g) {
        List<GoodsReceiptLine> lines = lineStore.findLines(tenantId, g.getId());
        return mapper.toDetail(g, sum(lines, GoodsReceiptLine::getReceivedQty), sum(lines,
                GoodsReceiptLine::getDamagedQty), lines.stream().map(l -> mapper.toLine(l,
                        GoodsReceiptRules.expiredAt(l.getExpiryDate(), g.getDocDate()))).toList(),
                orders.of(tenantId, g.getId()).stream().map(mapper::toOrder).toList());
    }

    private static BigDecimal sum(List<GoodsReceiptLine> lines, Function<GoodsReceiptLine, BigDecimal> qty) {
        return lines.stream().map(qty).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
    private static Map<String, Object> snapshot(GoodsReceiptDetailResponse g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", g.docNo());
        m.put("status", g.status());
        m.put("branchId", g.branchId().toString());
        m.put("supplierId", g.supplier().id().toString());
        m.put("docDate", g.docDate().toString());
        m.put("challanNo", g.challanNo());
        m.put("challanDate", g.challanDate() == null ? null : g.challanDate().toString());
        m.put("purchaseOrders", g.orders().stream().map(GoodsReceiptOrderResponse::docNo).toList());
        List<Map<String, String>> lines = new ArrayList<>();
        for (GoodsReceiptLineResponse l : g.lines()) {
            Map<String, String> line = new LinkedHashMap<>();
            line.put("itemId", l.itemId().toString());
            line.put("batchNo", l.batchNo());
            line.put("expiryDate", l.expiryDate().toString());
            line.put("mrp", l.mrp());
            line.put("receivedQty", l.receivedQty());
            line.put("freeQty", l.freeQty());
            line.put("shortQty", l.shortQty());
            line.put("excessQty", l.excessQty());
            line.put("damagedQty", l.damagedQty());
            lines.add(line);
        }
        m.put("lines", lines);
        return m;
    }

    private static Map<String, Object> statusSnapshot(String status, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", status);
        if (reason != null) {
            m.put("cancelReason", reason);
        }
        return m;
    }
}

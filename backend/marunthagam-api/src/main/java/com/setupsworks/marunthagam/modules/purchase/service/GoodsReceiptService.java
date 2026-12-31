package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.identity.api.UserBranches;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules.Quantities;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.OrderAllocation;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptStore;
import com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckStore;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptStore.Header;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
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

    public static final String VIEW = "purchase.grn.view";
    public static final String MANAGE = "purchase.grn.manage";
    /** The number series document type (a platform list row added by V202612031800). */
    static final String DOC_TYPE = "GRN";
    static final int MIN_SEARCH = 2;

    private final GoodsReceiptStore store;
    private final ReceiptOrders orders;
    private final GrnCheckStore checks;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final UserBranches userBranches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final GoodsReceiptProperties properties;
    private final Clock clock;

    GoodsReceiptService(GoodsReceiptStore store, ReceiptOrders orders, GrnCheckStore checks, SupplierLookup suppliers, CatalogFacade catalog,
            BranchDirectory branches, UserBranches userBranches, BranchFiscalYear years, NumberSeriesFacade numbers,
            PermissionChecker permissions, AuditRecorder audit, GoodsReceiptProperties properties, Clock clock) {
        this.store = store;
        this.orders = orders;
        this.checks = checks;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.branches = branches;
        this.userBranches = userBranches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive (quantities as text)

    public record GoodsReceiptSummary(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
            UUID supplierId, String supplierName, String challanNo, String status, int lineCount, String receivedQty,
            String damagedQty, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record GoodsReceiptPage(List<GoodsReceiptSummary> items, int page, int size, long totalItems,
            int totalPages) {
    }

    public record GoodsReceiptSupplier(UUID id, String code, String name) {
    }

    public record GoodsReceiptLine(int lineNo, UUID itemId, String itemCode, String itemName, String batchNo,
            LocalDate mfgDate, LocalDate expiryDate, boolean expired, String mrp, String receivedQty, String freeQty,
            String shortQty, String excessQty, String damagedQty, String notes) {
    }

    public record GoodsReceiptDetail(UUID id, UUID branchId, String branchName, UUID fyId, String docNo,
            LocalDate docDate, GoodsReceiptSupplier supplier, String challanNo, LocalDate challanDate, String notes,
            String status, Instant cancelledAt, String cancelReason, Instant createdAt, long version,
            String receivedQty, String damagedQty, List<GoodsReceiptLine> lines, List<GoodsReceiptOrder> orders) {
    }

    /** A purchase order the note received goods against. */
    public record GoodsReceiptOrder(UUID id, String docNo) {
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(GoodsReceiptDetail receipt, boolean replayed) {
    }

    public record BranchOption(UUID id, String name, String code, boolean headOffice) {
    }

    /** What the receive screen needs: the branches the person may receive at, the limits, the statuses. */
    public record GoodsReceiptOptions(List<BranchOption> branches, int maxLines, int notesMaxLength,
            int lineNotesMaxLength, int challanNoMaxLength, int batchNoMaxLength, int reasonMaxLength,
            List<String> statuses, int maxOrders) {
    }

    public record NewLine(UUID itemId, String batchNo, LocalDate mfgDate, LocalDate expiryDate, String mrp,
            String receivedQty, String freeQty, String shortQty, String excessQty, String damagedQty, String notes) {
    }

    public record NewReceipt(UUID supplierId, UUID branchId, String challanNo, LocalDate challanDate, String notes,
            List<NewLine> lines, List<UUID> purchaseOrderIds) {

        /** A note that is not made for any purchase order. */
        public NewReceipt(UUID supplierId, UUID branchId, String challanNo, LocalDate challanDate, String notes,
                List<NewLine> lines) {
            this(supplierId, branchId, challanNo, challanDate, notes, lines, List.of());
        }
    }

    public record Filters(String status, UUID supplierId, UUID branchId, String q, LocalDate from, LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public GoodsReceiptPage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? null : f.q().trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        String status = f.status() == null || f.status().isBlank() ? null : status(f.status()).name();
        GoodsReceiptStore.Filter filter = new GoodsReceiptStore.Filter(status, f.supplierId(), f.branchId(),
                search == null ? null : GoodsReceiptStore.likePattern(search), f.from(), f.to());
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<GoodsReceiptSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(GoodsReceiptService::summary).toList();
        return new GoodsReceiptPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public GoodsReceiptDetail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    @Transactional(readOnly = true)
    public GoodsReceiptOptions options() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        return new GoodsReceiptOptions(
                usableBranches(tenantId).stream()
                        .map(b -> new BranchOption(b.id(), b.name(), b.code(), b.headOffice())).toList(),
                properties.maxLines(), GoodsReceiptRules.NOTES_MAX, GoodsReceiptRules.LINE_NOTES_MAX,
                GoodsReceiptRules.CHALLAN_NO_MAX, GoodsReceiptRules.BATCH_NO_MAX, GoodsReceiptRules.REASON_MAX,
                Arrays.stream(GoodsReceiptStatus.values()).map(Enum::name).toList(), properties.maxOrders());
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(NewReceipt cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        LocalDate docDate = LocalDate.now(clock);
        List<GoodsReceiptStore.NewLine> lines = checkLines(cmd.lines(), docDate);
        String challanNo = challanNo(cmd.challanNo());
        GoodsReceiptRules.checkChallanDate(cmd.challanDate(), docDate);
        String notes = notes(cmd.notes());
        SupplierRef supplier = activeSupplier(tenantId, cmd.supplierId());
        checkItems(cmd.lines(), Set.of());
        UUID branchId = branch(tenantId, cmd.branchId());
        List<OrderAllocation.Share> shares = orders.plan(tenantId,
                orders.chosen(cmd.purchaseOrderIds(), properties.maxOrders()), supplier.id(), branchId, counted(lines));
        UUID fyId = years.on(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        UUID id;
        try {
            id = store.insert(new GoodsReceiptStore.NewReceipt(tenantId, branchId, fyId, docNo, docDate,
                    supplier.id(), challanNo, cmd.challanDate(), notes, idempotencyKey, userId, clock.instant()),
                    lines);
            orders.record(tenantId, id, shares, userId, clock.instant());
        } catch (DuplicateKeyException e) {
            // The same key arrived twice at the same moment: the unique index let one through, return that one.
            Header earlier = idempotencyKey == null ? null
                    : store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return replay(tenantId, earlier, cmd);
        }
        GoodsReceiptDetail receipt = detail(tenantId, find(tenantId, id, false));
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
    public GoodsReceiptDetail update(UUID id, NewReceipt cmd, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header receipt = find(tenantId, id, true);
        checkVersion(receipt, ifMatch);
        if (status(receipt.status()) != GoodsReceiptStatus.DRAFT) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_GRN_NOT_EDITABLE",
                    "This goods received note is cancelled, so it can't be changed.");
        }
        if (checks.findByReceipt(tenantId, id).filter(c -> "COMPLETED".equals(c.status())).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_GRN_NOT_EDITABLE",
                    "These goods were already checked and put away, so the note can't be changed.");
        }
        branch(tenantId, receipt.branchId());
        GoodsReceiptDetail before = detail(tenantId, receipt);
        List<GoodsReceiptStore.NewLine> lines = checkLines(cmd.lines(), receipt.docDate());
        String challanNo = challanNo(cmd.challanNo());
        GoodsReceiptRules.checkChallanDate(cmd.challanDate(), receipt.docDate());
        String notes = notes(cmd.notes());
        if (!receipt.supplierId().equals(cmd.supplierId())) {
            activeSupplier(tenantId, cmd.supplierId());
        }
        checkItems(cmd.lines(), before.lines().stream().map(GoodsReceiptLine::itemId).collect(Collectors.toSet()));
        orders.release(tenantId, id);
        List<OrderAllocation.Share> shares = orders.plan(tenantId,
                before.orders().stream().map(GoodsReceiptOrder::id).collect(Collectors.toCollection(LinkedHashSet::new)),
                cmd.supplierId(), receipt.branchId(), counted(lines));
        store.update(tenantId, id, cmd.supplierId(), challanNo, cmd.challanDate(), notes, lines, userId, clock.instant());
        orders.record(tenantId, id, shares, userId, clock.instant());
        GoodsReceiptDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GOODS_RECEIPT, id,
                "Changed goods received note " + receipt.docNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** DRAFT to CANCELLED, with a reason; the GRN stays on record. {@code ifMatch} is the version the screen read. */
    @Transactional
    public GoodsReceiptDetail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header receipt = find(tenantId, id, true);
        checkVersion(receipt, ifMatch);
        if (!status(receipt.status()).canCancel()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_GRN_NOT_CANCELLABLE",
                    "This goods received note is already cancelled.");
        }
        String reason = GoodsReceiptRules.clean(reasonText);
        if (reason == null || reason.length() > GoodsReceiptRules.REASON_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_REASON_INVALID",
                    "Say why you are cancelling, in up to " + GoodsReceiptRules.REASON_MAX + " characters.")
                    .setProperty("field", "reason");
        }
        UUID userId = TenantContext.userId().orElse(null);
        store.markCancelled(tenantId, id, reason, userId, clock.instant());
        GoodsReceiptDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GOODS_RECEIPT, id,
                "Cancelled goods received note " + receipt.docNo()).before(statusSnapshot(receipt.status(), null))
                .after(statusSnapshot(after.status(), reason)));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private Created replay(UUID tenantId, Header earlier, NewReceipt cmd) {
        if (!earlier.supplierId().equals(cmd.supplierId()) || earlier.lineCount() != cmd.lines().size()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different goods received note.");
        }
        return new Created(detail(tenantId, earlier), true);
    }

    /** Count, quantity, MRP, date and duplicate checks (no database needed); returns the lines parsed. */
    private List<GoodsReceiptStore.NewLine> checkLines(List<NewLine> lines, LocalDate docDate) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_LINES_REQUIRED",
                    "Add at least one medicine to the goods received note.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_TOO_MANY_LINES",
                    "A goods received note can have at most " + properties.maxLines()
                            + " lines. Split it into two notes.").setProperty("field", "lines");
        }
        Set<String> seen = new HashSet<>();
        List<GoodsReceiptStore.NewLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            String path = "lines[" + i + "]";
            if (l.itemId() == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_ITEM_REQUIRED",
                        "Choose the medicine.").setProperty("field", path + ".itemId");
            }
            String batchNo = GoodsReceiptRules.batchNo(l.batchNo(), path + ".batchNo");
            if (l.expiryDate() == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_EXPIRY_REQUIRED",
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
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_NOTES_INVALID",
                        "Notes can be up to " + GoodsReceiptRules.LINE_NOTES_MAX + " characters.")
                        .setProperty("field", path + ".notes");
            }
            if (!seen.add(GoodsReceiptRules.lineKey(l.itemId(), batchNo, l.expiryDate()))) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_DUPLICATE_BATCH",
                        "This medicine with the same batch and expiry is already on the note. Add its quantities to "
                                + "that line instead.").setProperty("field", path + ".batchNo");
            }
            out.add(new GoodsReceiptStore.NewLine(l.itemId(), batchNo, l.mfgDate(), l.expiryDate(), mrp,
                    q.received(), q.free(), q.shortQty(), q.excess(), q.damaged(), lineNotes));
        }
        return out;
    }

    /** Per line (numbered as stored, from 1), what counts against an order. */
    private static List<OrderAllocation.Received> counted(List<GoodsReceiptStore.NewLine> lines) {
        List<OrderAllocation.Received> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            GoodsReceiptStore.NewLine l = lines.get(i);
            out.add(new OrderAllocation.Received(i + 1, l.itemId(),
                    ReceiptOrders.counts(l.receivedQty(), l.damagedQty())));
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
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_CHALLAN_NO_INVALID",
                    "The challan / bill number can be up to " + GoodsReceiptRules.CHALLAN_NO_MAX + " characters.")
                    .setProperty("field", "challanNo");
        }
        return t;
    }

    private static String notes(String text) {
        String t = GoodsReceiptRules.clean(text);
        if (t != null && t.length() > GoodsReceiptRules.NOTES_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_NOTES_INVALID",
                    "Notes can be up to " + GoodsReceiptRules.NOTES_MAX + " characters.").setProperty("field", "notes");
        }
        return t;
    }

    /** {@code already}: medicines on the note before the change stay allowed, even when no longer sold. */
    private void checkItems(List<NewLine> lines, Set<UUID> already) {
        for (int i = 0; i < lines.size(); i++) {
            String field = "lines[" + i + "].itemId";
            ItemRef item = catalog.findItem(lines.get(i).itemId()).orElseThrow(() -> new MarunthagamException(
                    HttpStatus.NOT_FOUND, "PURCHASE_GRN_ITEM_NOT_FOUND", "This medicine doesn't exist.")
                    .setProperty("field", field));
            if (already.contains(item.id())) {
                continue;
            }
            if (!item.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_ITEM_INACTIVE",
                        item.name() + " is not active, so it can't be received.").setProperty("field", field);
            }
            if (item.discontinued()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_DISCONTINUED",
                        item.name() + " is discontinued, so it can't be received.").setProperty("field", field);
            }
        }
    }

    private SupplierRef activeSupplier(UUID tenantId, UUID supplierId) {
        SupplierRef s = suppliers.find(tenantId, supplierId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!s.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_SUPPLIER_INACTIVE",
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
                    () -> new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_BRANCH_REQUIRED",
                "Choose the branch the goods arrived at.").setProperty("field", "branchId");
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PURCHASE_GRN_NOT_FOUND", "This goods received note doesn't exist."));
    }

    private static void checkVersion(Header receipt, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != receipt.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static GoodsReceiptStatus status(String text) {
        try {
            return GoodsReceiptStatus.valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_STATUS_INVALID",
                    "Status must be one of " + Arrays.stream(GoodsReceiptStatus.values()).map(Enum::name)
                            .collect(Collectors.joining(", ")) + ".").setProperty("field", "status");
        }
    }

    private GoodsReceiptDetail detail(UUID tenantId, Header h) {
        List<GoodsReceiptLine> lines = store.lines(tenantId, h.id()).stream()
                .map(l -> new GoodsReceiptLine(l.lineNo(), l.itemId(), l.itemCode(), l.itemName(), l.batchNo(),
                        l.mfgDate(), l.expiryDate(), GoodsReceiptRules.expiredAt(l.expiryDate(), h.docDate()),
                        mrp(l.mrp()), qty(l.receivedQty()), qty(l.freeQty()), qty(l.shortQty()), qty(l.excessQty()),
                        qty(l.damagedQty()), l.notes()))
                .toList();
        return new GoodsReceiptDetail(h.id(), h.branchId(), h.branchName(), h.fyId(), h.docNo(), h.docDate(),
                new GoodsReceiptSupplier(h.supplierId(), h.supplierCode(), h.supplierName()), h.challanNo(),
                h.challanDate(), h.notes(), h.status(), h.cancelledAt(), h.cancelReason(), h.createdAt(), h.version(),
                qty(h.receivedQty()), qty(h.damagedQty()), lines,
                orders.of(tenantId, h.id()).stream().map(o -> new GoodsReceiptOrder(o.id(), o.docNo())).toList());
    }

    private static GoodsReceiptSummary summary(Header h) {
        return new GoodsReceiptSummary(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.supplierId(),
                h.supplierName(), h.challanNo(), h.status(), h.lineCount(), qty(h.receivedQty()),
                qty(h.damagedQty()), h.version());
    }

    private static String mrp(BigDecimal v) {
        return v.setScale(GoodsReceiptRules.MRP_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static String qty(BigDecimal v) {
        return v.setScale(GoodsReceiptRules.QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static Map<String, Object> snapshot(GoodsReceiptDetail g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", g.docNo());
        m.put("status", g.status());
        m.put("branchId", g.branchId().toString());
        m.put("supplierId", g.supplier().id().toString());
        m.put("docDate", g.docDate().toString());
        m.put("challanNo", g.challanNo());
        m.put("challanDate", g.challanDate() == null ? null : g.challanDate().toString());
        m.put("purchaseOrders", g.orders().stream().map(GoodsReceiptOrder::docNo).toList());
        List<Map<String, String>> lines = new ArrayList<>();
        for (GoodsReceiptLine l : g.lines()) {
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

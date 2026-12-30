package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.StockTransfers;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferStore.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferStore.Source;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock transfers between branches (INV-08 core, used by chain indents PUR-20). Dispatch takes stock out of the sending
 * branch batch by batch, earliest expiry first (TRANSFER_OUT); the transfer is IN_TRANSIT until the receiving branch
 * confirms (TRANSFER_IN, same batch identity) or the sender cancels it (the stock goes back to its own batches). Needs
 * inventory.transfer.view / .manage; the person must work at the branch they send from, receive at or cancel from. A
 * transfer between two GSTINs needs a tax invoice, which the taxation module makes; while one is live the transfer can't
 * be cancelled.
 * Rules (builder's, confidence C): expired, blocked or recalled batches are never sent; the whole quantity must be there.
 */
@Service
public class StockTransferService implements StockTransfers {

    public static final String VIEW = "inventory.transfer.view";
    public static final String MANAGE = "inventory.transfer.manage";
    private static final String DOC_TYPE = "STF";
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");

    @Schema(name = "StockTransferSummary")
    public record Summary(UUID id, UUID fromBranchId, String fromBranchName, UUID toBranchId, String toBranchName,
            String docNo, LocalDate docDate, String status, long lines, UUID indentId, Instant dispatchedAt) {
    }

    @Schema(name = "StockTransferPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "StockTransferLine")
    public record LineView(int lineNo, UUID itemId, String itemName, String hsn, String batchNo, LocalDate expiry, String mrp,
            String qty, String value) {
    }

    /** One end of the transfer as the delivery challan prints it. */
    @Schema(name = "StockTransferSite")
    public record SiteView(String branchName, String legalName, String gstin, String address, String stateCode) {
    }

    @Schema(name = "StockTransferBranchOption")
    public record BranchOption(UUID id, String name, String code) {
    }

    @Schema(name = "StockTransferOptions")
    public record Options(List<BranchOption> fromBranches, List<BranchOption> toBranches, int maxLines, boolean canManage) {
    }

    @Schema(name = "StockTransferDetail")
    public record Detail(UUID id, UUID fromBranchId, String fromBranchName, UUID toBranchId, String toBranchName,
            String docNo, LocalDate docDate, String status, String notes, UUID indentId, Instant dispatchedAt,
            Instant receivedAt, Instant cancelledAt, String cancelReason, long version, List<LineView> lines,
            SiteView from, SiteView to, String totalValue, String supply, boolean taxInvoiceNeeded, String taxInvoiceNo) {
    }

    @Schema(name = "StockTransferNewLine")
    public record NewLine(UUID itemId, String qty) {
    }

    @Schema(name = "StockTransferNew")
    public record NewTransfer(UUID fromBranchId, UUID toBranchId, String notes, List<NewLine> lines) {
    }

    private final StockTransferStore store;
    private final NumberSeriesFacade numbers;
    private final FinancialYearLookup years;
    private final BranchAccess branchAccess;
    private final BranchDirectory branches;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;

    StockTransferService(StockTransferStore store, NumberSeriesFacade numbers, FinancialYearLookup years,
            BranchAccess branchAccess, BranchDirectory branches, AuditRecorder audit, PermissionChecker permissions,
            Clock clock) {
        this.store = store;
        this.numbers = numbers;
        this.years = years;
        this.branchAccess = branchAccess;
        this.branches = branches;
        this.audit = audit;
        this.permissions = permissions;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public Page list(String status, UUID fromBranchId, UUID toBranchId, UUID indentId, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (status != null && !status.isBlank() && !Set.of("IN_TRANSIT", "RECEIVED", "CANCELLED").contains(status)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_TRANSFER_STATUS_INVALID",
                    "Status must be IN_TRANSIT, RECEIVED or CANCELLED.");
        }
        var filter = new StockTransferStore.Filter(status == null || status.isBlank() ? null : status, fromBranchId,
                toBranchId, indentId);
        long total = store.count(tenantId, filter);
        long offset = (long) page * size;
        List<Summary> rows = offset >= total ? List.of() : store.page(tenantId, filter, (int) offset, size).stream()
                .map(h -> new Summary(h.id(), h.fromBranchId(), h.fromBranchName(), h.toBranchId(), h.toBranchName(),
                        h.docNo(), h.docDate(), h.status(), h.lineCount(), h.indentId(), h.dispatchedAt())).toList();
        return new Page(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ writes

    /** Sends stock from a branch the person works at. */
    @Transactional
    public Detail create(NewTransfer cmd) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        requireBranch(tenantId, cmd.fromBranchId(), "fromBranchId");
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_TRANSFER_LINES_REQUIRED",
                    "Add at least one medicine to send.").setProperty("field", "lines");
        }
        List<Request> lines = new ArrayList<>();
        for (int i = 0; i < cmd.lines().size(); i++) {
            NewLine l = cmd.lines().get(i);
            lines.add(new Request(l.itemId(), qty(l.qty(), "lines[" + i + "].qty")));
        }
        Sent sent = send(tenantId, cmd.fromBranchId(), cmd.toBranchId(), null, lines, cmd.notes(), userId);
        return detail(tenantId, find(tenantId, sent.transferId(), false));
    }

    /** The receiving branch confirms it: the stock goes into its own batches. */
    @Transactional
    public Detail receive(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header t = find(tenantId, id, true);
        requireBranch(tenantId, t.toBranchId(), "toBranchId");
        checkVersion(t, ifMatch);
        inTransit(t);
        Instant now = clock.instant();
        for (StockTransferStore.Line l : store.lines(tenantId, id)) {
            Source s = new Source(l.batchId(), l.batchNo(), l.expiry(), l.mrp(), l.ptr(), l.pts(), l.sellingRate(),
                    l.purchaseRate(), l.landedCost(), l.qty());
            UUID batch = store.credit(tenantId, t.toBranchId(), l.itemId(), s, l.qty(), null, id, l.id(), userId, now);
            store.setReceivedBatch(tenantId, l.id(), batch);
        }
        if (!store.finish(tenantId, id, t.version(), "RECEIVED", null, userId, now)) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STOCK_TRANSFER, id,
                "Received stock transfer " + t.docNo() + " at " + t.toBranchName()));
        return detail(tenantId, find(tenantId, id, false));
    }

    /** The sender takes it back while it is still in transit: each line returns to its own batch. */
    @Transactional
    public Detail cancel(UUID id, String reason, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header t = find(tenantId, id, true);
        requireBranch(tenantId, t.fromBranchId(), "fromBranchId");
        checkVersion(t, ifMatch);
        inTransit(t);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 200 || why.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_TRANSFER_REASON_INVALID",
                    "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        store.taxInvoiceNo(tenantId, id).ifPresent(no -> {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_TRANSFER_INVOICED",
                    "Tax invoice " + no + " was made for this transfer. Cancel the invoice first.");
        });
        Instant now = clock.instant();
        for (StockTransferStore.Line l : store.lines(tenantId, id)) {
            Source s = new Source(l.batchId(), l.batchNo(), l.expiry(), l.mrp(), l.ptr(), l.pts(), l.sellingRate(),
                    l.purchaseRate(), l.landedCost(), l.qty());
            store.credit(tenantId, t.fromBranchId(), l.itemId(), s, l.qty(), l.batchId(), id, l.id(), userId, now);
        }
        if (!store.finish(tenantId, id, t.version(), "CANCELLED", why, userId, now)) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.STOCK_TRANSFER, id,
                "Cancelled stock transfer " + t.docNo() + ": " + why));
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ the facade for other modules

    @Override
    @Transactional
    public Sent dispatch(UUID tenantId, UUID fromBranchId, UUID toBranchId, UUID indentId, List<Request> lines,
            String notes, UUID userId) {
        return send(tenantId, fromBranchId, toBranchId, indentId, lines, notes, userId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Brief> briefs(UUID tenantId, Collection<UUID> ids) {
        return store.byIds(tenantId, ids).stream().map(h -> new Brief(h.id(), h.docNo(), h.status(), h.toBranchId())).toList();
    }

    // ------------------------------------------------------------------ the one way stock is sent

    private Sent send(UUID tenantId, UUID from, UUID to, UUID indentId, List<Request> requests, String notes, UUID userId) {
        if (from == null || to == null || from.equals(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_TRANSFER_BRANCHES_INVALID",
                    "Choose two different branches: one to send from and one to send to.").setProperty("field", "toBranchId");
        }
        var known = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        if (!known.contains(from) || !known.contains(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_TRANSFER_BRANCHES_INVALID",
                    "Choose branches of this business.").setProperty("field", "toBranchId");
        }
        if (branches.open(tenantId).stream().noneMatch(b -> b.id().equals(to))) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_BRANCH_SWITCHED_OFF",
                    "The receiving branch is switched off.").setProperty("field", "toBranchId");
        }
        Set<UUID> seen = new HashSet<>();
        for (Request r : requests) {
            if (r.itemId() == null || !seen.add(r.itemId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_TRANSFER_DUPLICATE_ITEM",
                        "This medicine is already on the transfer. Change its quantity instead.");
            }
        }
        String cleaned = notes == null || notes.isBlank() ? null : notes.trim();
        if (cleaned != null && (cleaned.length() > 300 || cleaned.matches(".*\\p{Cntrl}.*"))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_TRANSFER_NOTES_INVALID",
                    "Notes can be up to 300 characters.").setProperty("field", "notes");
        }
        Instant now = clock.instant();
        LocalDate day = LocalDate.now(clock.withZone(java.time.ZoneId.of("Asia/Kolkata")));
        UUID fyId = years.forBranchOn(from, day).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY,
                "INVENTORY_TRANSFER_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(from, DOC_TYPE, fyId, null).number();
        UUID id = Uuids.v7();
        store.insertHeader(new StockTransferStore.NewHeader(tenantId, id, from, to, fyId, docNo, day, cleaned, indentId,
                userId, now));
        Map<UUID, BigDecimal> sentByItem = new LinkedHashMap<>();
        int lineNo = 1;
        for (Request r : requests) {
            BigDecimal need = r.qty();
            for (Source s : store.lockSources(tenantId, from, r.itemId(), day)) {
                if (need.signum() <= 0) {
                    break;
                }
                BigDecimal take = need.min(s.qty());
                UUID lineId = store.insertLine(tenantId, id, lineNo++, r.itemId(), s, take, userId, now);
                if (!store.debit(tenantId, from, s.batchId(), take, "TRANSFER_OUT", id, lineId, userId, now)) {
                    throw insufficient(r.itemId());
                }
                need = need.subtract(take);
            }
            if (need.signum() > 0) {
                throw insufficient(r.itemId());
            }
            sentByItem.put(r.itemId(), r.qty());
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_TRANSFER, id,
                "Stock transfer " + docNo + " sent, " + requests.size() + (requests.size() == 1 ? " medicine" : " medicines")));
        return new Sent(id, docNo, sentByItem);
    }

    private static MarunthagamException insufficient(UUID itemId) {
        return new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_INSUFFICIENT_STOCK",
                "The sending branch doesn't have enough unexpired stock of one of the medicines.")
                .setProperty("itemId", itemId.toString());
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
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_TRANSFER_QTY_INVALID",
                "Enter a quantity above 0 and below 100000, with up to 3 decimals.").setProperty("field", field);
    }

    private void requireBranch(UUID tenantId, UUID branchId, String field) {
        if (branchId == null || !branchAccess.usable(tenantId, TenantContext.userId().orElse(null), List.of(branchId)).contains(branchId)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_TRANSFER_BRANCH_INVALID",
                    "You can only do this for a branch you work at.").setProperty("field", field);
        }
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "INVENTORY_TRANSFER_NOT_FOUND", "This stock transfer doesn't exist."));
    }

    private static void inTransit(Header t) {
        if (!"IN_TRANSIT".equals(t.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_TRANSFER_NOT_IN_TRANSIT",
                    "This transfer is " + t.status().toLowerCase().replace('_', ' ') + ", so it can't be changed.");
        }
    }

    private static void checkVersion(Header t, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != t.version()) {
            throw conflict();
        }
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    /**
     * The challan facts. The value of a line is its quantity at the batch's purchase rate (2 decimals, half up), the value
     * the goods are carried at; no tax is charged on a transfer within one registration. A transfer between two GSTINs is a
     * supply (CGST Act s. 25(4), Schedule I): {@code supply} says so and {@code taxInvoiceNeeded} is true, because a challan
     * alone does not cover it; {@code taxInvoiceNo} is its live tax invoice, made by the taxation module.
     */
    private Detail detail(UUID tenantId, Header h) {
        List<LineView> lines = store.lines(tenantId, h.id()).stream().map(l -> new LineView(l.lineNo(), l.itemId(),
                l.itemName(), l.hsn(), l.batchNo(), l.expiry(), l.mrp().toPlainString(), l.qty().toPlainString(),
                l.qty().multiply(l.purchaseRate()).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString())).toList();
        BigDecimal total = lines.stream().map(l -> new BigDecimal(l.value())).reduce(BigDecimal.ZERO, BigDecimal::add);
        var sites = store.sites(tenantId, h.fromBranchId(), h.toBranchId());
        SiteView from = site(sites.get(0));
        SiteView to = site(sites.get(1));
        boolean between = from.gstin() != null && to.gstin() != null && !from.gstin().equals(to.gstin());
        return new Detail(h.id(), h.fromBranchId(), h.fromBranchName(), h.toBranchId(), h.toBranchName(), h.docNo(),
                h.docDate(), h.status(), h.notes(), h.indentId(), h.dispatchedAt(), h.receivedAt(), h.cancelledAt(),
                h.cancelReason(), h.version(), lines, from, to, total.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                between ? "BETWEEN_REGISTRATIONS" : "SAME_REGISTRATION", between,
                store.taxInvoiceNo(tenantId, h.id()).orElse(null));
    }

    private static SiteView site(StockTransferStore.Site s) {
        return new SiteView(s.branchName(), s.legalName(), s.gstin(), s.address(), s.stateCode());
    }

    /** Branches the person sends from (the ones they work at) and every branch they can send to. */
    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        var all = branches.branches(tenantId);
        var mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all.stream().map(BranchDirectory.BranchSummary::id).toList());
        return new Options(all.stream().filter(b -> mine.contains(b.id())).map(b -> new BranchOption(b.id(), b.name(), b.code())).toList(),
                all.stream().filter(BranchDirectory.BranchSummary::active).map(b -> new BranchOption(b.id(), b.name(), b.code())).toList(), 200, permissions.has(MANAGE));
    }
}

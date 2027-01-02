package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.StockTransfers;
import com.setupsworks.marunthagam.modules.inventory.domain.StockTransfer;
import com.setupsworks.marunthagam.modules.inventory.domain.StockTransferLine;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockTransferLineRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockTransferRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferOptionsResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferSiteResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockTransferSummaryResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.StockTransferMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.BatchPrices;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Posting;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferLineRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferQueries.Header;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferQueries.Source;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockTransferRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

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

    private static final String DOC_TYPE = "STF";
    private static final String SOURCE = "STOCK_TRANSFER";
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");

    private final StockTransferRepository transfers;
    private final StockTransferLineRepository transferLines;
    private final StockTransferQueries store;
    private final StockLedger ledger;
    private final NumberSeriesFacade numbers;
    private final FinancialYearLookup years;
    private final BranchAccess branchAccess;
    private final BranchDirectory branches;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final StockTransferMapper mapper;

    StockTransferService(StockTransferRepository transfers, StockTransferLineRepository transferLines,
            StockTransferQueries store, StockLedger ledger, NumberSeriesFacade numbers, FinancialYearLookup years,
            BranchAccess branchAccess, BranchDirectory branches, AuditRecorder audit, PermissionChecker permissions,
            Clock clock, StockTransferMapper mapper) {
        this.mapper = mapper;
        this.transfers = transfers;
        this.transferLines = transferLines;
        this.store = store;
        this.ledger = ledger;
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
    public StockTransferPageResponse list(String status, UUID fromBranchId, UUID toBranchId, UUID indentId, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        if (status != null && !status.isBlank() && !Set.of("IN_TRANSIT", "RECEIVED", "CANCELLED").contains(status)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_TRANSFER_STATUS_INVALID",
                    "Status must be IN_TRANSIT, RECEIVED or CANCELLED.");
        }
        var filter = new StockTransferQueries.Filter(status == null || status.isBlank() ? null : status, fromBranchId,
                toBranchId, indentId);
        long total = store.count(tenantId, filter);
        long offset = (long) page * size;
        List<StockTransferSummaryResponse> rows = offset >= total ? List.of() : store.page(tenantId, filter, (int) offset, size).stream()
                .map(mapper::toSummary).toList();
        return new StockTransferPageResponse(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public StockTransferDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id));
    }

    // ------------------------------------------------------------------ writes

    /** Sends stock from a branch the person works at. */
    @Transactional
    public StockTransferDetailResponse create(StockTransferRequest cmd) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        requireBranch(tenantId, cmd.fromBranchId(), "fromBranchId");
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_TRANSFER_LINES_REQUIRED",
                    "Add at least one medicine to send.").setProperty("field", "lines");
        }
        List<Request> lines = new ArrayList<>();
        for (int i = 0; i < cmd.lines().size(); i++) {
            StockTransferLineRequest l = cmd.lines().get(i);
            lines.add(new Request(l.itemId(), qty(l.qty(), "lines[" + i + "].qty")));
        }
        Sent sent = send(tenantId, cmd.fromBranchId(), cmd.toBranchId(), null, lines, cmd.notes(), userId);
        return detail(tenantId, find(tenantId, sent.transferId()));
    }

    /** The receiving branch confirms it: the stock goes into its own batches. */
    @Transactional
    public StockTransferDetailResponse receive(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        StockTransfer t = lock(tenantId, id);
        requireBranch(tenantId, t.getToBranchId(), "toBranchId");
        checkVersion(t, version);
        inTransit(t);
        Instant now = clock.instant();
        Posting in = new Posting(tenantId, t.getToBranchId(), "TRANSFER_IN", SOURCE, id, userId, now);
        for (StockTransferLine l : transferLines.findByTenantIdAndTransferIdOrderByLineNo(tenantId, id)) {
            // The same batch at the receiving branch keeps its prices; a new one takes the sender's.
            UUID batch = ledger.batch(in, new BatchPrices(l.getItemId(), l.getBatchNo(), l.getExpiryDate(), l.getMrp(), l.getPtr(),
                    l.getPts(), l.getSellingRate(), l.getPurchaseRate(), l.getLandedCost()), false);
            ledger.add(in, batch, l.getQty(), l.getId());
            l.receivedAs(batch);
        }
        t.receive(userId, now);
        StockTransferDetailResponse received = detail(tenantId, find(tenantId, id));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STOCK_TRANSFER, id,
                "Received stock transfer " + t.getDocNo() + " at " + received.toBranchName()));
        return received;
    }

    /** The sender takes it back while it is still in transit: each line returns to its own batch. */
    @Transactional
    public StockTransferDetailResponse cancel(UUID id, String reason, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        StockTransfer t = lock(tenantId, id);
        requireBranch(tenantId, t.getFromBranchId(), "fromBranchId");
        checkVersion(t, version);
        inTransit(t);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 200 || why.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_TRANSFER_REASON_INVALID",
                    "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        store.taxInvoiceNo(tenantId, id).ifPresent(no -> {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_TRANSFER_INVOICED",
                    "Tax invoice " + no + " was made for this transfer. Cancel the invoice first.");
        });
        Instant now = clock.instant();
        Posting back = new Posting(tenantId, t.getFromBranchId(), "TRANSFER_IN", SOURCE, id, userId, now);
        for (StockTransferLine l : transferLines.findByTenantIdAndTransferIdOrderByLineNo(tenantId, id)) {
            ledger.add(back, l.getBatchId(), l.getQty(), l.getId());
        }
        t.cancel(why, userId, now);
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.STOCK_TRANSFER, id,
                "Cancelled stock transfer " + t.getDocNo() + ": " + why));
        return detail(tenantId, find(tenantId, id));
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
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_TRANSFER_BRANCHES_INVALID",
                    "Choose two different branches: one to send from and one to send to.").setProperty("field", "toBranchId");
        }
        var known = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        if (!known.contains(from) || !known.contains(to)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_TRANSFER_BRANCHES_INVALID",
                    "Choose branches of this business.").setProperty("field", "toBranchId");
        }
        if (branches.open(tenantId).stream().noneMatch(b -> b.id().equals(to))) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "TENANCY_BRANCH_SWITCHED_OFF",
                    "The receiving branch is switched off.").setProperty("field", "toBranchId");
        }
        Set<UUID> seen = new HashSet<>();
        for (Request r : requests) {
            if (r.itemId() == null || !seen.add(r.itemId())) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_TRANSFER_DUPLICATE_ITEM",
                        "This medicine is already on the transfer. Change its quantity instead.");
            }
        }
        String cleaned = notes == null || notes.isBlank() ? null : notes.trim();
        if (cleaned != null && (cleaned.length() > 300 || cleaned.matches(".*\\p{Cntrl}.*"))) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_TRANSFER_NOTES_INVALID",
                    "Notes can be up to 300 characters.").setProperty("field", "notes");
        }
        Instant now = clock.instant();
        LocalDate day = LocalDate.now(clock.withZone(java.time.ZoneId.of("Asia/Kolkata")));
        UUID fyId = years.forBranchOn(from, day).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION,
                "INVENTORY_TRANSFER_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(from, DOC_TYPE, fyId, null).number();
        StockTransfer transfer = transfers.save(new StockTransfer(tenantId, from, to, fyId, docNo, day, cleaned, indentId, userId, now));
        UUID id = transfer.getId();
        Posting out = new Posting(tenantId, from, "TRANSFER_OUT", SOURCE, id, userId, now);        Map<UUID, BigDecimal> sentByItem = new LinkedHashMap<>();
        int lineNo = 1;
        for (Request r : requests) {
            BigDecimal need = r.qty();
            for (Source s : store.lockSources(tenantId, from, r.itemId(), day)) {
                if (need.signum() <= 0) {
                    break;
                }
                BigDecimal take = need.min(s.qty());
                StockTransferLine line = transferLines.save(new StockTransferLine(tenantId, id, lineNo++, r.itemId(), s.batchId(), s.batchNo(),
                        s.expiry(), s.mrp(), s.ptr(), s.pts(), s.sellingRate(), s.purchaseRate(), s.landedCost(), take, userId, now));
                if (!ledger.take(out, s.batchId(), take, line.getId())) {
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
        return new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_INSUFFICIENT_STOCK",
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
        throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_TRANSFER_QTY_INVALID",
                "Enter a quantity above 0 and below 100000, with up to 3 decimals.").setProperty("field", field);
    }

    private void requireBranch(UUID tenantId, UUID branchId, String field) {
        if (branchId == null || !branchAccess.usable(tenantId, TenantContext.userId().orElse(null), List.of(branchId)).contains(branchId)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_TRANSFER_BRANCH_INVALID",
                    "You can only do this for a branch you work at.").setProperty("field", field);
        }
    }

    private Header find(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(StockTransferService::notFound);
    }

    private StockTransfer lock(UUID tenantId, UUID id) {
        return transfers.findForUpdate(tenantId, id).orElseThrow(StockTransferService::notFound);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_TRANSFER_NOT_FOUND", "This stock transfer doesn't exist.");
    }

    private static void inTransit(StockTransfer t) {
        if (!t.isInTransit()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_TRANSFER_NOT_IN_TRANSIT",
                    "This transfer is " + t.getStatus().toLowerCase(Locale.ROOT).replace('_', ' ') + ", so it can't be changed.");
        }
    }

    private static void checkVersion(StockTransfer t, long version) {
        if (version != t.getVersion()) {
            throw conflict();
        }
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    /**
     * The challan facts. The value of a line is its quantity at the batch's purchase rate (2 decimals, half up), the value
     * the goods are carried at; no tax is charged on a transfer within one registration. A transfer between two GSTINs is a
     * supply (CGST Act s. 25(4), Schedule I): {@code supply} says so and {@code taxInvoiceNeeded} is true, because a challan
     * alone does not cover it; {@code taxInvoiceNo} is its live tax invoice, made by the taxation module.
     */
    private StockTransferDetailResponse detail(UUID tenantId, Header h) {
        List<StockTransferLineResponse> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (StockTransferQueries.Line l : store.lines(tenantId, h.id())) {
            BigDecimal value = l.qty().multiply(l.purchaseRate()).setScale(2, RoundingMode.HALF_UP);
            total = total.add(value);
            lines.add(mapper.toLine(l, value));
        }
        var sites = store.sites(tenantId, h.fromBranchId(), h.toBranchId());
        StockTransferSiteResponse from = mapper.toSite(sites.get(0));
        StockTransferSiteResponse to = mapper.toSite(sites.get(1));
        boolean between = from.gstin() != null && to.gstin() != null && !from.gstin().equals(to.gstin());
        return mapper.toDetail(h, lines, from, to, total, between ? "BETWEEN_REGISTRATIONS" : "SAME_REGISTRATION", between,
                store.taxInvoiceNo(tenantId, h.id()).orElse(null));
    }

    /** Branches the person sends from (the ones they work at) and every branch they can send to. */
    @Transactional(readOnly = true)
    public StockTransferOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        var all = branches.branches(tenantId);
        var mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all.stream().map(BranchDirectory.BranchSummary::id).toList());
        return new StockTransferOptionsResponse(all.stream().filter(b -> mine.contains(b.id())).map(mapper::toBranch).toList(),
                all.stream().filter(BranchDirectory.BranchSummary::active).map(mapper::toBranch).toList(), 200, permissions.has("inventory.transfer.manage"));
    }
}

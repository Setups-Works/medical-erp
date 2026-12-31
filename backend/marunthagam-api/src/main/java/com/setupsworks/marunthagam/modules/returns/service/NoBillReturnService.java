package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.ReturnableItems;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.repository.NoBillReturnStore;
import com.setupsworks.marunthagam.modules.returns.repository.NoBillReturnStore.Sold;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnWriteStore;
import com.setupsworks.marunthagam.modules.returns.service.SalesReturnService.ReturnDetail;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A draft return without the bill (RET-09), only while the shop's setting {@code returns.no_bill_allowed} is on.
 *
 * <p>The shop's own sales stand in for the bill: a batch comes back only when this branch sold it over the counter in
 * the last {@code returns.no_bill_days} days, and never more than it sold less what already came back. The medicine
 * needs no prescription and no cold storage, is not expired, and the person says the pack is sealed. The refund is the
 * lower of what was last paid and the MRP. No GST is reversed: a GST credit note must name its invoice (R-42).
 */
@Service
public class NoBillReturnService {

    public static final String POST = "returns.sales.nobill";
    static final String ALLOWED = "returns.no_bill_allowed";
    static final String DAYS = "returns.no_bill_days";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final NoBillReturnStore goods;
    private final SalesReturnStore store;
    private final SalesReturnWriteStore writes;
    private final SalesReturnService reads;
    private final ReturnableItems items;
    private final SettingsFacade settings;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final ApprovalGate approvals;
    private final AuditRecorder audit;
    private final SalesReturnProperties properties;
    private final Clock clock;

    NoBillReturnService(NoBillReturnStore goods, SalesReturnStore store, SalesReturnWriteStore writes, SalesReturnService reads,
            ReturnableItems items, SettingsFacade settings, ReturnBranches branches, BranchFiscalYear years, NumberSeriesFacade numbers,
            PermissionChecker permissions, ApprovalGate approvals, AuditRecorder audit, SalesReturnProperties properties, Clock clock) {
        this.goods = goods;
        this.store = store;
        this.writes = writes;
        this.reads = reads;
        this.items = items;
        this.settings = settings;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.approvals = approvals;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    @Schema(name = "NoBillGoods", description = "A batch this branch sold lately. problem says why it can't come back without its bill; null when it can.")
    public record Goods(UUID batchId, UUID itemId, String itemName, String batchNo, LocalDate expiryDate, String available,
            String refundEach, LocalDate lastSoldOn, String problem) {
    }

    @Schema(name = "NoBillGoodsPage")
    public record GoodsFound(List<Goods> items, LocalDate soldSince, int limit) {
    }

    public record NewLine(UUID batchId, String qty, String restockState) {
    }

    public record NewReturn(UUID branchId, String customerName, String reasonCode, String notes, boolean sealed, List<NewLine> lines) {
    }

    @Transactional(readOnly = true)
    public GoodsFound search(UUID branchId, String q) {
        UUID tenantId = open(branchId);
        String search = SalesReturnRules.normaliseSearch(q);
        if (search == null || SalesReturnRules.searchTooShort(search)) {
            throw bad("RETURNS_SALES_SEARCH_TOO_SHORT", "Type at least " + SalesReturnRules.MIN_SEARCH + " letters to search.", "q");
        }
        LocalDate since = since();
        List<Sold> sold = goods.search(tenantId, branchId, since, SalesReturnRules.likePattern(search), properties.invoiceSearchLimit());
        Map<UUID, ReturnableItems.Facts> facts = facts(tenantId, sold);
        return new GoodsFound(sold.stream().map(s -> new Goods(s.batchId(), s.itemId(), s.itemName(), s.batchNo(), s.expiryDate(),
                money(available(s)), money(refundEach(s)), s.lastSoldOn(), problem(s, facts.get(s.itemId())))).toList(), since,
                properties.invoiceSearchLimit());
    }

    @Transactional
    public SalesReturnDraftService.Created create(NewReturn cmd, UUID idempotencyKey) {
        UUID tenantId = open(cmd.branchId());
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            UUID earlier = writes.idByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        String customer = SalesReturnRules.clean(cmd.customerName());
        if (customer == null || customer.length() > SalesReturnRules.CUSTOMER_NAME_MAX) {
            throw bad("RETURNS_SALES_CUSTOMER_REQUIRED", "Write who brought it back: there is no bill to show it.", "customerName");
        }
        if (!cmd.sealed()) {
            throw bad("RETURNS_NO_BILL_NOT_SEALED", "Without the bill, only a sealed pack can come back.", "sealed");
        }
        String wantedReason = cmd.reasonCode() == null ? "" : cmd.reasonCode().trim();
        String reason = store.reasons().stream().map(SalesReturnStore.Reason::code).filter(c -> c.equalsIgnoreCase(wantedReason))
                .findFirst().orElseThrow(() -> bad("RETURNS_SALES_REASON_INVALID", "Choose a reason from the list.", "reasonCode"));
        String notes = SalesReturnRules.clean(cmd.notes());
        if (notes != null && notes.length() > SalesReturnRules.NOTES_MAX) {
            throw bad("RETURNS_SALES_NOTES_INVALID", "Notes can be up to " + SalesReturnRules.NOTES_MAX + " characters.", "notes");
        }
        List<SalesReturnWriteStore.NewLine> rows = lines(tenantId, cmd);
        BigDecimal total = rows.stream().map(SalesReturnWriteStore.NewLine::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDate today = today();
        UUID fyId = years.on(cmd.branchId(), today).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY,
                "RETURNS_SALES_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String returnNo = numbers.next(cmd.branchId(), SalesReturnDraftService.DOC_TYPE, fyId, null).number();
        UUID id;
        try {
            id = writes.insert(new SalesReturnWriteStore.NewReturn(tenantId, cmd.branchId(), fyId, returnNo, today, null, null, customer,
                    reason, notes, total, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, total, idempotencyKey, userId, clock.instant()),
                    rows);
        } catch (DuplicateKeyException e) {
            // The failed insert ended this transaction; the person sends the same key again and gets the return that won.
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "This return is being saved already. Look at the list.");
        }
        writes.markNoBill(tenantId, id);
        String summary = "Sales return " + returnNo + " without a bill, ₹" + total.setScale(2, RoundingMode.HALF_UP).toPlainString();
        approvals.check("RETURN", id, returnNo, cmd.branchId(), total, summary, userId);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_RETURN, id, "Draft sales return " + returnNo + " without a bill")
                .after(Map.of("returnNo", returnNo, "status", "DRAFT", "withoutBill", true, "sealed", true, "net", total.toPlainString(),
                        "lines", rows.stream().map(l -> l.itemName() + " " + l.batchNo() + " x " + l.qty().toPlainString())
                                .collect(Collectors.joining(", ")))));
        return new SalesReturnDraftService.Created(reads.read(tenantId, id), false);
    }

    /** Posting pays money out on the shop's word, so a manager does it, and only while the shop still allows it. */
    void requirePosting() {
        permissions.require(POST);
        requireAllowed();
    }

    private List<SalesReturnWriteStore.NewLine> lines(UUID tenantId, NewReturn cmd) {
        List<NewLine> wanted = cmd.lines();
        if (wanted == null || wanted.isEmpty()) {
            throw bad("RETURNS_SALES_LINES_REQUIRED", "Add at least one medicine to the return.", "lines");
        }
        if (wanted.size() > properties.maxLines()) {
            throw bad("RETURNS_SALES_TOO_MANY_LINES", "A return can have at most " + properties.maxLines()
                    + " lines. Split it into two returns.", "lines");
        }
        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < wanted.size(); i++) {
            NewLine l = wanted.get(i);
            if (l == null || l.batchId() == null) {
                throw bad("RETURNS_SALES_LINE_REQUIRED", "Choose the medicine.", "lines[" + i + "].batchId");
            }
            if (!ids.add(l.batchId())) {
                throw refused("RETURNS_SALES_DUPLICATE_LINE", "This batch is already on the return. Change its quantity instead.",
                        "lines[" + i + "].batchId");
            }
        }
        goods.lockBatches(ids);
        Map<UUID, Sold> sold = goods.batches(tenantId, cmd.branchId(), since(), ids).stream()
                .collect(Collectors.toMap(Sold::batchId, Function.identity()));
        Map<UUID, ReturnableItems.Facts> facts = facts(tenantId, sold.values());
        List<SalesReturnWriteStore.NewLine> out = new ArrayList<>();
        for (int i = 0; i < wanted.size(); i++) {
            NewLine l = wanted.get(i);
            String path = "lines[" + i + "]";
            Sold s = sold.get(l.batchId());
            if (s == null) {
                throw refused("RETURNS_NO_BILL_NOT_SOLD_HERE", "This branch has not sold this batch in the last " + settings.number(DAYS)
                        + " days. Ask for the bill.", path + ".batchId");
            }
            String problem = problem(s, facts.get(s.itemId()));
            if (problem != null) {
                throw refused("RETURNS_NO_BILL_NOT_ALLOWED", s.itemName() + ": " + problem, path + ".batchId");
            }
            BigDecimal qty = SalesReturnRules.qty(l.qty(), path + ".qty");
            if (qty.compareTo(available(s)) > 0) {
                throw refused("RETURNS_QTY_EXCEEDS_SOLD", s.itemName() + ": only " + available(s).stripTrailingZeros().toPlainString()
                        + " can come back without a bill.", path + ".qty");
            }
            String restock = SalesReturnRules.restockState(l.restockState()).orElseThrow(() -> bad("RETURNS_SALES_RESTOCK_STATE_INVALID",
                    "Choose saleable, not saleable or decide later.", path + ".restockState")).name();
            BigDecimal amount = SalesReturnRules.taxable(qty, refundEach(s));
            out.add(new SalesReturnWriteStore.NewLine(null, s.itemId(), s.itemName(), s.batchId(), s.batchNo(), qty, refundEach(s),
                    BigDecimal.ZERO, amount, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, amount, restock));
        }
        return out;
    }

    /** Why this batch can't come back without its bill; null when it can. */
    private String problem(Sold s, ReturnableItems.Facts f) {
        if (f == null) {
            return "it is no longer in the medicine list. Ask for the bill.";
        }
        // The schedule on the sale counts too: the master may have been changed since.
        if (f.prescription() || !properties.noBillSchedules().contains(f.schedule())
                || s.scheduleSold() != null && !properties.noBillSchedules().contains(s.scheduleSold())) {
            return "only medicines sold without a prescription can come back. Ask for the bill.";
        }
        if (f.coldChain()) {
            return "it needs cold storage, so it can't come back.";
        }
        if (s.expiryDate() == null || s.expiryDate().isBefore(today())) {
            return s.expiryDate() == null ? "its expiry date is not known." : "it has expired.";
        }
        if (available(s).signum() == 0) {
            return "everything sold lately has already come back.";
        }
        return null;
    }

    private Map<UUID, ReturnableItems.Facts> facts(UUID tenantId, java.util.Collection<Sold> sold) {
        return items.find(tenantId, sold.stream().map(Sold::itemId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(ReturnableItems.Facts::itemId, Function.identity()));
    }

    private static BigDecimal available(Sold s) {
        return SalesReturnRules.returnable(s.soldQty(), s.returnedQty());
    }

    /** Never more than was paid: rounded down to the 4 decimals stored. */
    private static BigDecimal refundEach(Sold s) {
        BigDecimal paid = s.paidEach().setScale(SalesReturnRules.SCALE, RoundingMode.DOWN);
        return s.mrp() == null ? paid : paid.min(s.mrp());
    }

    private SalesReturnDraftService.Created replay(UUID tenantId, UUID earlierId, NewReturn cmd) {
        ReturnDetail earlier = reads.read(tenantId, earlierId);
        if (!earlier.noBill() || !earlier.branchId().equals(cmd.branchId()) || cmd.lines() == null
                || earlier.lines().size() != cmd.lines().size()) {
            throw refused("COMMON_IDEMPOTENCY_MISMATCH", "This request was already used for a different sales return.", null);
        }
        return new SalesReturnDraftService.Created(earlier, true);
    }

    private UUID open(UUID branchId) {
        permissions.require(SalesReturnDraftService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (branches.usable(tenantId).stream().map(BranchSummary::id).noneMatch(b -> b.equals(branchId))) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_SALES_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        requireAllowed();
        return tenantId;
    }

    private void requireAllowed() {
        if (!settings.flag(ALLOWED)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_NO_BILL_OFF",
                    "Your shop doesn't take medicines back without the bill. The owner can turn it on in Settings.");
        }
    }

    private LocalDate since() {
        return today().minusDays(settings.number(DAYS));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static String money(BigDecimal v) {
        return v.setScale(SalesReturnRules.SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException bad(String code, String message, String path) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", path);
    }

    private static MarunthagamException refused(String code, String message, String path) {
        MarunthagamException e = new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
        return path == null ? e : e.setProperty("field", path);
    }
}

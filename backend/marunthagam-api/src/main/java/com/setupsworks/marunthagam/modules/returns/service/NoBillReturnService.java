package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.ReturnableItems;
import com.setupsworks.marunthagam.modules.returns.domain.NoteTotals;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine.Content;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules.RestockState;
import com.setupsworks.marunthagam.modules.returns.dto.request.NoBillReturnLineRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.NoBillReturnRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.NoBillGoodsPageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.NoBillGoodsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.AmountText;
import com.setupsworks.marunthagam.modules.returns.repository.NoBillGoodsRepository;
import com.setupsworks.marunthagam.modules.returns.repository.NoBillGoodsRepository.Sold;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnBatchRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnLineRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    private final NoBillGoodsRepository goods;
    private final SalesReturnRepository returns;
    private final SalesReturnLineRepository returnLines;
    private final ReturnPlaceRepository places;
    private final ReturnBatchRepository batches;
    private final SalesReturnService reads;
    private final ReturnableItems items;
    private final LookupLists lookups;
    private final SettingsFacade settings;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final ApprovalGate approvals;
    private final AuditRecorder audit;
    private final SalesReturnProperties properties;
    private final Clock clock;

    NoBillReturnService(NoBillGoodsRepository goods, SalesReturnRepository returns, SalesReturnLineRepository returnLines,
            ReturnPlaceRepository places, ReturnBatchRepository batches, SalesReturnService reads, ReturnableItems items,
            LookupLists lookups, SettingsFacade settings, ReturnBranches branches, BranchFiscalYear years,
            NumberSeriesFacade numbers, PermissionChecker permissions, ApprovalGate approvals, AuditRecorder audit,
            SalesReturnProperties properties, Clock clock) {
        this.goods = goods;
        this.returns = returns;
        this.returnLines = returnLines;
        this.places = places;
        this.batches = batches;
        this.reads = reads;
        this.items = items;
        this.lookups = lookups;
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

    @Transactional(readOnly = true)
    public NoBillGoodsPageResponse search(UUID branchId, String q) {
        UUID tenantId = open(branchId);
        String search = SalesReturnRules.normaliseSearch(q);
        if (search == null || SalesReturnRules.searchTooShort(search)) {
            throw bad("RETURNS_SALES_SEARCH_TOO_SHORT", "Type at least " + SalesReturnRules.MIN_SEARCH + " letters to search.", "q");
        }
        LocalDate since = since();
        List<Sold> sold = goods.search(tenantId, branchId, since, SearchText.contains(search), properties.invoiceSearchLimit());
        Map<UUID, ReturnableItems.Facts> facts = facts(tenantId, sold);
        return new NoBillGoodsPageResponse(sold.stream().map(s -> new NoBillGoodsResponse(s.getBatchId(), s.getItemId(),
                s.getItemName(), s.getBatchNo(), s.getExpiryDate(), AmountText.money(available(s)),
                AmountText.money(refundEach(s)), s.getLastSoldOn(), problem(s, facts.get(s.getItemId())))).toList(), since,
                properties.invoiceSearchLimit());
    }

    @Transactional
    public SalesReturnDraftService.Created create(NoBillReturnRequest cmd, UUID idempotencyKey) {
        UUID tenantId = open(cmd.branchId());
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            returns.lock(SalesReturnDraftService.lockKey(tenantId, idempotencyKey));
            SalesReturn earlier = returns.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, cmd);
            }
        }
        String customer = SalesReturnRules.clean(cmd.customerName());
        if (customer == null || customer.length() > SalesReturnRules.CUSTOMER_NAME_MAX) {
            throw bad("RETURNS_SALES_CUSTOMER_REQUIRED", "Write who brought it back: there is no bill to show it.", "customerName");
        }
        if (!Boolean.TRUE.equals(cmd.sealed())) {
            throw bad("RETURNS_NO_BILL_NOT_SEALED", "Without the bill, only a sealed pack can come back.", "sealed");
        }
        String wantedReason = cmd.reasonCode() == null ? "" : cmd.reasonCode().trim();
        String reason = lookups.options(SalesReturnService.REASONS).stream().map(LookupLists.LookupItem::code).filter(c -> c.equalsIgnoreCase(wantedReason))
                .findFirst().orElseThrow(() -> bad("RETURNS_SALES_REASON_INVALID", "Choose a reason from the list.", "reasonCode"));
        String notes = SalesReturnRules.clean(cmd.notes());
        if (notes != null && notes.length() > SalesReturnRules.NOTES_MAX) {
            throw bad("RETURNS_SALES_NOTES_INVALID", "Notes can be up to " + SalesReturnRules.NOTES_MAX + " characters.", "notes");
        }
        List<Content> rows = lines(tenantId, cmd);
        NoteTotals totals = SalesReturnDraftService.totals(rows);
        BigDecimal total = totals.getGrand();
        LocalDate today = today();
        UUID fyId = years.on(cmd.branchId(), today).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION,
                "RETURNS_SALES_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String returnNo = numbers.next(cmd.branchId(), SalesReturnDraftService.DOC_TYPE, fyId, null).number();
        Instant now = clock.instant();
        SalesReturn draft = new SalesReturn(tenantId, new SalesReturn.Header(places.getReferenceById(cmd.branchId()), fyId,
                returnNo, today, null, null, customer), reason, notes, totals, idempotencyKey, userId, now);
        SalesReturnDraftService.saveNew(returns, returnLines, draft, rows, userId, now);
        UUID id = draft.getId();
        String summary = "Sales return " + returnNo + " without a bill, ₹" + AmountText.rupees(total);
        approvals.check(ReturnPostingChecks.APPROVAL_TYPE, id, returnNo, cmd.branchId(), total, summary, userId);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_RETURN, id, "Draft sales return " + returnNo + " without a bill")
                .after(Map.of("returnNo", returnNo, "status", "DRAFT", "withoutBill", true, "sealed", true, "net", total.toPlainString(),
                        "lines", rows.stream().map(l -> l.itemName() + " " + l.batchNo() + " x " + l.qty().toPlainString())
                                .collect(Collectors.joining(", ")))));
        return new SalesReturnDraftService.Created(reads.detail(draft), false);
    }

    /** Posting pays money out on the shop's word, so a manager does it, and only while the shop still allows it. */
    void requirePosting() {
        permissions.require(POST);
        requireAllowed();
    }

    private List<Content> lines(UUID tenantId, NoBillReturnRequest cmd) {
        List<NoBillReturnLineRequest> wanted = cmd.lines();
        if (wanted == null || wanted.isEmpty()) {
            throw bad("RETURNS_SALES_LINES_REQUIRED", "Add at least one medicine to the return.", "lines");
        }
        if (wanted.size() > properties.maxLines()) {
            throw bad("RETURNS_SALES_TOO_MANY_LINES", "A return can have at most " + properties.maxLines()
                    + " lines. Split it into two returns.", "lines");
        }
        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < wanted.size(); i++) {
            NoBillReturnLineRequest l = wanted.get(i);
            if (l == null || l.batchId() == null) {
                throw bad("RETURNS_SALES_LINE_REQUIRED", "Choose the medicine.", "lines[" + i + "].batchId");
            }
            if (!ids.add(l.batchId())) {
                throw refused("RETURNS_SALES_DUPLICATE_LINE", "This batch is already on the return. Change its quantity instead.",
                        "lines[" + i + "].batchId");
            }
        }
        goods.lockBatches(ids);
        Map<UUID, Sold> sold = goods.batches(tenantId, cmd.branchId(), since(), ids, ids.size()).stream()
                .collect(Collectors.toMap(Sold::getBatchId, Function.identity()));
        Map<UUID, ReturnableItems.Facts> facts = facts(tenantId, sold.values());
        List<Content> out = new ArrayList<>();
        for (int i = 0; i < wanted.size(); i++) {
            NoBillReturnLineRequest l = wanted.get(i);
            String path = "lines[" + i + "]";
            Sold s = sold.get(l.batchId());
            if (s == null) {
                throw refused("RETURNS_NO_BILL_NOT_SOLD_HERE", "This branch has not sold this batch in the last " + settings.number(DAYS)
                        + " days. Ask for the bill.", path + ".batchId");
            }
            String problem = problem(s, facts.get(s.getItemId()));
            if (problem != null) {
                throw refused("RETURNS_NO_BILL_NOT_ALLOWED", s.getItemName() + ": " + problem, path + ".batchId");
            }
            BigDecimal qty = SalesReturnRules.qty(l.qty(), path + ".qty");
            if (qty.compareTo(available(s)) > 0) {
                throw refused("RETURNS_QTY_EXCEEDS_SOLD", s.getItemName() + ": only " + available(s).stripTrailingZeros().toPlainString()
                        + " can come back without a bill.", path + ".qty");
            }
            RestockState restock = SalesReturnRules.restockState(l.restockState()).orElseThrow(() -> bad("RETURNS_SALES_RESTOCK_STATE_INVALID",
                    "Choose saleable, not saleable or decide later.", path + ".restockState"));
            BigDecimal amount = SalesReturnRules.taxable(qty, refundEach(s));
            out.add(new Content(null, s.getItemId(), s.getItemName(), batches.getReferenceById(s.getBatchId()),
                    s.getBatchNo(), qty, refundEach(s),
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
                || s.getScheduleSold() != null && !properties.noBillSchedules().contains(s.getScheduleSold())) {
            return "only medicines sold without a prescription can come back. Ask for the bill.";
        }
        if (f.coldChain()) {
            return "it needs cold storage, so it can't come back.";
        }
        if (s.getExpiryDate() == null || s.getExpiryDate().isBefore(today())) {
            return s.getExpiryDate() == null ? "its expiry date is not known." : "it has expired.";
        }
        if (available(s).signum() == 0) {
            return "everything sold lately has already come back.";
        }
        return null;
    }

    private Map<UUID, ReturnableItems.Facts> facts(UUID tenantId, Collection<Sold> sold) {
        return items.find(tenantId, sold.stream().map(Sold::getItemId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(ReturnableItems.Facts::itemId, Function.identity()));
    }

    private static BigDecimal available(Sold s) {
        return SalesReturnRules.returnable(s.getSoldQty(), s.getReturnedQty());
    }

    /** Never more than was paid: rounded down to the 4 decimals stored. */
    private static BigDecimal refundEach(Sold s) {
        BigDecimal paid = s.getPaidEach().setScale(SalesReturnRules.SCALE, RoundingMode.DOWN);
        return s.getMrp() == null ? paid : paid.min(s.getMrp());
    }

    private SalesReturnDraftService.Created replay(SalesReturn first, NoBillReturnRequest cmd) {
        SalesReturnDetailResponse earlier = reads.detail(first);
        if (!earlier.noBill() || !earlier.branchId().equals(cmd.branchId()) || cmd.lines() == null
                || earlier.lines().size() != cmd.lines().size()) {
            throw refused("COMMON_IDEMPOTENCY_MISMATCH", "This request was already used for a different sales return.", null);
        }
        return new SalesReturnDraftService.Created(earlier, true);
    }

    private UUID open(UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (branches.usable(tenantId).stream().map(BranchSummary::id).noneMatch(b -> b.equals(branchId))) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_SALES_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        requireAllowed();
        return tenantId;
    }

    private void requireAllowed() {
        if (!settings.flag(ALLOWED)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_NO_BILL_OFF",
                    "Your shop doesn't take medicines back without the bill. The owner can turn it on in Settings.");
        }
    }

    private LocalDate since() {
        return today().minusDays(settings.number(DAYS));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static MarunthagamException bad(String code, String message, String path) {
        return new MarunthagamException(ErrorKind.INVALID, code, message).setProperty("field", path);
    }

    private static MarunthagamException refused(String code, String message, String path) {
        MarunthagamException e = new MarunthagamException(ErrorKind.RULE_VIOLATION, code, message);
        return path == null ? e : e.setProperty("field", path);
    }
}

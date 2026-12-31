package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.domain.CashFigures;
import com.setupsworks.marunthagam.modules.sales.domain.CashShift;
import com.setupsworks.marunthagam.modules.sales.domain.CashShift.Status;
import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;
import com.setupsworks.marunthagam.modules.sales.dto.request.CashShiftCloseRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.CashShiftCountRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.CashShiftOpenRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftBranchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftDenominationResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftReportResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftTenderResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftTransactionPageResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.CashShiftMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.CashShiftRepository;
import com.setupsworks.marunthagam.modules.sales.repository.CashShiftRepository.Sales;
import com.setupsworks.marunthagam.modules.sales.repository.CashShiftRepository.Transaction;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counter closing (POS-14): a shift is one cash-drawer session at a branch counter. Open it with a float; at close count the cash by
 * denomination. Expected cash = float + the cash kept from the bills posted in the shift (bill total less what was paid by UPI, card,
 * wallet or credit) + the cash taken for gift vouchers (less voucher refunds) - the cash refunds paid out (posted credit notes of the branch settled as REFUND in the window). The difference is stored and needs a note when it is not zero. Closing freezes a snapshot (bills, sales, per tender,
 * expected, counted) as the day-end report; an open shift's figures are live. One open shift per branch; denominations come from the
 * {@code cash_denomination} list. Needs sales.shift.view; opening and closing need sales.shift.manage at a branch the person works at. Builder's rules, confidence C.
 */
@Service
public class CashShiftService {

    public static final String VIEW = "sales.shift.view";
    public static final String MANAGE = "sales.shift.manage";
    private static final String DENOMINATIONS = "cash_denomination";
    private static final int NOTE_MAX = 200;
    private static final int COUNT_MAX = 1_000_000;

    /** An open shift has no end yet. */
    private static final Instant NO_END = Instant.parse("9999-12-31T00:00:00Z");

    private final CashShiftRepository shifts;
    private final CashShiftMapper mapper;
    private final SaleReferences references;
    private final LookupLists lookups;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;

    CashShiftService(CashShiftRepository shifts, CashShiftMapper mapper, SaleReferences references, LookupLists lookups, BranchDirectory branches, BranchAccess branchAccess, AuditRecorder audit, PermissionChecker permissions, Clock clock) {
        this.shifts = shifts;
        this.mapper = mapper;
        this.references = references;
        this.lookups = lookups;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.audit = audit;
        this.permissions = permissions;
        this.clock = clock;
    }

    private Set<UUID> mine(UUID tenantId) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    private List<CashShiftDenominationResponse> denominations() {
        return lookups.options(DENOMINATIONS).stream().map(o -> new CashShiftDenominationResponse(Integer.parseInt(o.code()), o.label())).sorted((a, b) -> Integer.compare(b.value(), a.value())).toList();
    }

    @Transactional(readOnly = true)
    public CashShiftOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        return new CashShiftOptionsResponse(branches.open(tenantId).stream().filter(b -> mine.contains(b.id())).map(b -> new CashShiftBranchResponse(b.id(), b.name())).toList(), denominations(), NOTE_MAX, permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public CashShiftPageResponse list(String status, UUID branchId, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("OPEN") && !st.equals("CLOSED")) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_SHIFT_STATUS_INVALID", "Status must be OPEN, CLOSED or ALL.");
        }
        Set<UUID> mine = mine(tenantId);
        if (branchId != null && !mine.contains(branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_SHIFT_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        var scope = branchId != null ? Set.of(branchId) : mine;
        Page<CashShift> found = shifts.findLatest(tenantId, scope, st == null ? List.of(Status.values()) : List.of(Status.valueOf(st)),
                Paging.at(page, size));
        return new CashShiftPageResponse(found.map(mapper::toSummary).getContent(), page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public CashShiftReportResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return report(find(tenantId, id));
    }

    /** The open shift of a branch with live figures, or null. */
    @Transactional(readOnly = true)
    public CashShiftReportResponse current(UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (branchId == null || !mine(tenantId).contains(branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_SHIFT_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        return shifts.findOpen(tenantId, branchId).map(this::report).orElse(null);
    }

    /** The counter transactions of a shift: the bills posted at the branch while it was open (live for an open shift), newest first. */
    @Transactional(readOnly = true)
    public CashShiftTransactionPageResponse transactions(UUID id, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        CashShift shift = find(tenantId, id);
        Page<Transaction> found = shifts.findTransactions(tenantId, shift.getBranchId(), shift.getOpenedAt(), end(shift), Paging.at(page, size));
        return new CashShiftTransactionPageResponse(found.map(mapper::toTransaction).getContent(), page, size, found.getTotalElements(),
                found.getTotalPages());
    }

    @Transactional
    public CashShiftReportResponse open(CashShiftOpenRequest in, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        CashShift earlier = opened(tenantId, idempotencyKey);
        if (earlier != null) {
            return report(earlier);
        }
        Set<UUID> mine = mine(tenantId);
        UUID branch = in.branchId() == null && mine.size() == 1 ? mine.iterator().next() : in.branchId();
        if (branch == null || !mine.contains(branch)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_SHIFT_BRANCH_INVALID", "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        BigDecimal openingFloat = amount(in.openingFloat());
        // One request at a time: the same key sent twice together opens one shift, another gets the message below.
        shifts.lockKey("cash-shift:" + tenantId + ":" + branch);
        earlier = opened(tenantId, idempotencyKey);
        if (earlier != null) {
            return report(earlier);
        }
        if (shifts.findOpen(tenantId, branch).isPresent()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_SHIFT_ALREADY_OPEN", "This counter already has an open shift. Close it first.");
        }
        CashShift shift = shifts.saveAndFlush(new CashShift(tenantId, references.of(SaleBranch.class, branch), openingFloat, idempotencyKey, userId, clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CASH_SHIFT, shift.getId(), "Opened a counter shift with a float of " + money(openingFloat)));
        return report(shift);
    }

    private CashShift opened(UUID tenantId, UUID key) {
        return key == null ? null : shifts.findByTenantIdAndIdempotencyKey(tenantId, key).orElse(null);
    }

    @Transactional
    public CashShiftReportResponse close(UUID id, CashShiftCloseRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        CashShift shift = visible(tenantId, shifts.findForUpdate(tenantId, id));
        if (shift.getStatus() != Status.OPEN) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_SHIFT_NOT_OPEN", "This shift is already closed.");
        }
        if (shift.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Set<Integer> allowed = new HashSet<>();
        denominations().forEach(d -> allowed.add(d.value()));
        Set<Integer> seen = new HashSet<>();
        List<CashShift.Count> counts = new ArrayList<>();
        List<CashShiftCountRequest> entries = in.counts() == null ? List.of() : in.counts();
        BigDecimal counted = BigDecimal.ZERO;
        for (int i = 0; i < entries.size(); i++) {
            CashShiftCountRequest e = entries.get(i);
            String at = "counts[" + i + "].";
            if (e.denomination() == null || !allowed.contains(e.denomination())) {
                throw new MarunthagamException(ErrorKind.INVALID, "SALES_SHIFT_DENOMINATION_INVALID", "Choose a denomination from the list.").setProperty("field", at + "denomination");
            }
            if (!seen.add(e.denomination())) {
                throw new MarunthagamException(ErrorKind.INVALID, "SALES_SHIFT_DENOMINATION_DUPLICATE", "Count each denomination once.").setProperty("field", at + "denomination");
            }
            if (e.count() == null || e.count() < 0 || e.count() > COUNT_MAX) {
                throw new MarunthagamException(ErrorKind.INVALID, "SALES_SHIFT_COUNT_INVALID", "Enter a whole number of notes or coins, 0 or more.").setProperty("field", at + "count");
            }
            BigDecimal amount = BigDecimal.valueOf(e.denomination()).multiply(BigDecimal.valueOf(e.count())).setScale(4, RoundingMode.UNNECESSARY);
            counted = counted.add(amount);
            counts.add(new CashShift.Count(e.denomination(), e.count(), amount));
        }
        Instant now = clock.instant();
        CashFigures live = figures(shift, now);
        BigDecimal expected = shift.expected(live);
        BigDecimal variance = counted.subtract(expected);
        String note = in.note() == null || in.note().isBlank() ? null : in.note().trim().replaceAll("\\s+", " ");
        if (note != null && (note.length() < 3 || note.length() > NOTE_MAX || note.chars().anyMatch(Character::isISOControl))) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_SHIFT_NOTE_INVALID", "Write a note of 3 to " + NOTE_MAX + " characters, on one line.").setProperty("field", "note");
        }
        if (variance.signum() != 0 && note == null) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_SHIFT_VARIANCE_NOTE_REQUIRED",
                    "The cash is " + money(variance.abs()) + (variance.signum() < 0 ? " short" : " over") + ". Write a note to explain it.").setProperty("field", "note");
        }
        shift.close(live, counted, counts, note, TenantContext.userId().orElse(null), now);
        shifts.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CASH_SHIFT, id, "Closed a counter shift: expected " + money(expected) + ", counted " + money(counted) + (variance.signum() == 0 ? "" : ", difference " + money(variance))));
        return report(shift);
    }

    // ------------------------------------------------------------------ helpers

    private CashShift find(UUID tenantId, UUID id) {
        return visible(tenantId, shifts.findByTenantIdAndId(tenantId, id));
    }

    private CashShift visible(UUID tenantId, Optional<CashShift> found) {
        return found.filter(s -> mine(tenantId).contains(s.getBranchId()))
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_SHIFT_NOT_FOUND", "This shift doesn't exist."));
    }

    private static Instant end(CashShift shift) {
        return shift.getClosedAt() == null ? NO_END : shift.getClosedAt();
    }

    /** What came in and went out at the branch since the shift was opened. */
    private CashFigures figures(CashShift shift, Instant to) {
        UUID tenantId = shift.getTenantId();
        Sales sales = shifts.sumSales(tenantId, shift.getBranchId(), shift.getOpenedAt(), to);
        Map<String, BigDecimal> tenders = new LinkedHashMap<>();
        tenders.put("CASH", sales.getCash());
        shifts.sumOtherTenders(tenantId, shift.getBranchId(), shift.getOpenedAt(), to).forEach(t -> tenders.put(t.getName(), t.getAmount()));
        return new CashFigures(sales.getBills(), sales.getTotal(), tenders,
                shifts.sumCashRefunds(tenantId, shift.getBranchId(), shift.getOpenedAt(), to),
                shifts.sumVoucherCash(tenantId, shift.getBranchId(), shift.getOpenedAt(), to));
    }

    /** A closed shift shows what was frozen when it was closed. */
    private static CashFigures frozen(CashShift shift) {
        Map<String, BigDecimal> tenders = new LinkedHashMap<>();
        shift.getTenders().forEach(t -> tenders.put(t.getTender(), t.getAmount()));
        return new CashFigures(shift.getBillsCount(), shift.getSalesTotal(), tenders, shift.getCashRefunds(), shift.getVoucherCash());
    }

    private CashShiftReportResponse report(CashShift shift) {
        boolean live = shift.getStatus() == Status.OPEN;
        CashFigures f = live ? figures(shift, NO_END) : frozen(shift);
        Map<String, String> labels = new LinkedHashMap<>();
        lookups.options("pos_tender").forEach(o -> labels.put(o.code(), o.label()));
        return new CashShiftReportResponse(shift.getId(), shift.getBranchId(), shift.getBranchName(), shift.getStatus().name(), shift.getOpenedAt(),
                shift.getOpenedBy(), shift.getClosedAt(), shift.getClosedBy(), money(shift.getOpeningFloat()), f.bills(), money(f.salesTotal()),
                f.tenders().entrySet().stream().map(e -> new CashShiftTenderResponse(e.getKey(), labels.getOrDefault(e.getKey(), e.getKey()), money(e.getValue()))).toList(),
                money(f.tenders().getOrDefault("CASH", BigDecimal.ZERO)), money(live ? shift.expected(f) : shift.getExpectedCash()),
                money(shift.getCountedCash()), money(shift.getVariance()), shift.getCloseNote(), shift.getCounts().stream().map(mapper::toCount).toList(),
                live, shift.getVersion(), money(f.refunds()), money(f.voucherCash()),
                shifts.sumCardMachines(shift.getTenantId(), shift.getBranchId(), shift.getOpenedAt(), end(shift)).stream().map(mapper::toCardMachine).toList());
    }

    private static BigDecimal amount(String text) {
        BigDecimal v;
        try {
            v = new BigDecimal(text == null ? "" : text.trim());
        } catch (NumberFormatException e) {
            v = null;
        }
        if (v == null || v.signum() < 0 || v.scale() > 2 || v.compareTo(new BigDecimal("99999999")) > 0) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_SHIFT_FLOAT_INVALID", "Enter the opening cash, 0 or more, with up to 2 decimals.").setProperty("field", "openingFloat");
        }
        return v.setScale(4, RoundingMode.UNNECESSARY);
    }

    private static String money(BigDecimal v) {
        return SalesText.amount(v);
    }
}

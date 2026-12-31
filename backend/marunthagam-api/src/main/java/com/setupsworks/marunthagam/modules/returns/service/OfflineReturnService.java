package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.SoldLine;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnCreateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnLineRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.repository.OfflineReturnRepository;
import com.setupsworks.marunthagam.modules.returns.repository.OfflineReturnRepository.Row;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SoldLineRepository;
import com.setupsworks.marunthagam.modules.sales.api.ReturnableBills;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Envelope;
import com.setupsworks.marunthagam.modules.sync.api.OfflineDocumentPoster;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.validation.constraints.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sales returns taken while the counter was cut off (RET-01, POS-15): goods back against a bill, the money given back at
 * once. The return is saved as a draft and then posted, both by the ordinary services, so every rule, stock movement and
 * audit entry is theirs. Posting is its own transaction on purpose: when the value needs an approval the draft stays, the
 * approver sees it, and a manager's retry posts it afterwards.
 */
@Service
class OfflineReturnService implements OfflineDocumentPoster, ReturnableBills {

    static final String KIND = "RETURN";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final OfflineReturnRepository bills;
    private final SoldLineRepository soldLines;
    private final SalesCreditNoteRepository creditNotes;
    private final LookupLists lookups;
    private final SalesReturnDraftService drafts;
    private final ReturnPostingService posting;
    private final ApprovalGate approvals;
    private final PermissionChecker permissions;
    private final JsonMapper json;

    OfflineReturnService(OfflineReturnRepository bills, SoldLineRepository soldLines,
            SalesCreditNoteRepository creditNotes, LookupLists lookups, SalesReturnDraftService drafts,
            ReturnPostingService posting, ApprovalGate approvals, PermissionChecker permissions, JsonMapper json) {
        this.bills = bills;
        this.soldLines = soldLines;
        this.creditNotes = creditNotes;
        this.lookups = lookups;
        this.drafts = drafts;
        this.posting = posting;
        this.approvals = approvals;
        this.permissions = permissions;
        this.json = json;
    }

    /** The signed payload. The bill is named by its id, or by its key when it was made offline and had no id yet. */
    record Payload(UUID branchId, UUID invoiceId, UUID billKey, String reasonCode, List<Line> returnLines, AtCounter offline) {
    }

    record Line(Integer lineNo, String qty, boolean saleable) {
    }

    /** {@code total}: what was given back. {@code docNo}: the credit note number printed, null when there was none. */
    record AtCounter(BigDecimal total, String docNo) {
    }

    // ------------------------------------------------------------------ what the computer keeps

    @Override
    @Transactional(readOnly = true)
    public Optional<Recent> recent(UUID branchId, LocalDate since, int limit) {
        if (!permissions.has(SalesReturnService.MANAGE)) {
            return Optional.empty();
        }
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, List<Row>> newest = bills.recent(tenantId, branchId, since, limit).stream()
                .collect(Collectors.groupingBy(Row::getInvoiceId, LinkedHashMap::new, Collectors.toList()));
        return Optional.of(new Recent(lookups.options(SalesReturnService.REASONS).stream().map(r -> new Reason(r.code(), r.label())).toList(),
                approvals.approvalAbove(ReturnPostingChecks.APPROVAL_TYPE).map(BigDecimal::toPlainString).orElse(null),
                newest.values().stream().map(lines -> new Bill(lines.getFirst().getInvoiceId(), lines.getFirst().getKey(), lines.getFirst().getDocNo(),
                        lines.getFirst().getDocDate(), lines.getFirst().getCustomerName(),
                        lines.stream().map(l -> new ReturnableBills.Line(l.getLineNo(), l.getItemName(), l.getBatchNo(), plain(l.getQty()),
                                plain(l.getReturnedQty()), plain(l.getTotal()))).toList())).toList()));
    }

    private static String plain(BigDecimal v) {
        return v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }

    // ------------------------------------------------------------------ what arrives

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public void authorise() {
        permissions.require(SalesReturnService.MANAGE);
    }

    @Override
    public UUID branchOf(String payload) {
        Payload p = read(payload);
        return p == null || p.returnLines() == null || p.returnLines().stream().anyMatch(l -> l == null || l.lineNo() == null)
                || p.offline() == null || p.offline().total() == null ? null : p.branchId();
    }

    @Override
    public Posted post(Envelope document, boolean reviewed) {
        authorise(); // the services behind the screens leave the permission to their controller
        UUID tenantId = TenantContext.requireTenantId();
        Payload p = read(document.payload());
        LocalDate day = LocalDate.ofInstant(document.issuedAt(), INDIA);
        UUID invoiceId = p.invoiceId() != null ? p.invoiceId()
                : p.billKey() == null ? null : bills.invoiceByKey(tenantId, p.billKey()).orElse(null);
        if (invoiceId == null) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_OFFLINE_BILL_MISSING",
                    "The bill of this return has not been accepted. Accept the bill first, then try the return again.");
        }
        if (bills.notPaidInMoney(tenantId, invoiceId)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_OFFLINE_NOT_PAID_IN_MONEY",
                    "This bill was on credit or paid with a voucher, so its return can't be a cash refund.");
        }
        Map<Integer, SoldLine> sold = soldLines.findByTenantIdAndInvoiceIdOrderByLineNo(tenantId, invoiceId).stream()
                .collect(Collectors.toMap(SoldLine::getLineNo, l -> l));
        List<SalesReturnLineRequest> lines = new ArrayList<>();
        BigDecimal ours = BigDecimal.ZERO;
        for (Line l : p.returnLines()) {
            SoldLine line = sold.get(l.lineNo());
            lines.add(new SalesReturnLineRequest(line == null ? null : line.getId(), l.qty(), l.saleable() ? "SALEABLE" : "NOT_SALEABLE"));
            // A missing line or a bad quantity is refused by name when the return is saved.
            if (line != null && l.qty() != null && QTY.matcher(l.qty()).matches()) {
                ours = ours.add(SalesReturnRules.prorate(line.getLineTotal(), new BigDecimal(l.qty()), line.getQty()));
            }
        }
        ours = ours.setScale(2, RoundingMode.HALF_UP);
        // Before anything is saved: a draft would already count as goods taken back.
        if (!reviewed && ours.compareTo(p.offline().total()) != 0) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_OFFLINE_TOTAL_MISMATCH",
                    "The counter gave back ₹" + p.offline().total().toPlainString() + " but the server comes to ₹" + ours.toPlainString()
                            + ". Check the return before posting it.");
        }
        SalesReturnDetailResponse draft = drafts.create(new SalesReturnCreateRequest(invoiceId, p.reasonCode(),
                "Taken while the counter was offline", lines), document.key(), day).salesReturn();
        String number = p.offline().docNo();
        try {
            return posted(draft, document, day, number);
        } catch (MarunthagamException e) {
            if (!reviewed || number == null || !NUMBER_PROBLEMS.contains(e.code())) {
                throw e;
            }
            return posted(draft, document, day, null);
        }
    }

    private static final java.util.regex.Pattern QTY = java.util.regex.Pattern.compile("\\d{1,9}(\\.\\d{1,4})?");
    private static final java.util.Set<String> NUMBER_PROBLEMS = java.util.Set.of("RETURNS_OFFLINE_NUMBER_USED", "TENANCY_DEVICE_NUMBER_INVALID");

    private Posted posted(SalesReturnDetailResponse draft, Envelope document, LocalDate day, String number) {
        SalesReturnDetailResponse done = posting.postSales(draft.id(), "REFUND", draft.version(), document.key(),
                new ReturnPostingService.Offline(day, document.deviceId(), number));
        return new Posted(done.id(), creditNotes.findNumber(TenantContext.requireTenantId(), done.id()).orElse(done.returnNo()));
    }

    private Payload read(String payload) {
        try {
            return json.readValue(payload, Payload.class);
        } catch (JacksonException e) {
            return null;
        }
    }
}

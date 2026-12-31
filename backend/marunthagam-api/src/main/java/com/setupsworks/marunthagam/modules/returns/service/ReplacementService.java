package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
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
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.returns.domain.NoteNumber;
import com.setupsworks.marunthagam.modules.returns.domain.Replacement;
import com.setupsworks.marunthagam.modules.returns.domain.ReplacementLine;
import com.setupsworks.marunthagam.modules.returns.domain.ReplacementRules;
import com.setupsworks.marunthagam.modules.returns.domain.ReplacementStatus;
import com.setupsworks.marunthagam.modules.returns.domain.ReplacementSupply;
import com.setupsworks.marunthagam.modules.returns.dto.request.ReplacementCreateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.ReplacementLineRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.ReplacementSupplyLineRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.ReplacementSupplyRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementCreatedResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementInvoiceResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementPageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementReturnLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReplacementSupplyResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.AmountText;
import com.setupsworks.marunthagam.modules.returns.mapper.ReplacementMapper;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementSpecifications;
import com.setupsworks.marunthagam.modules.returns.repository.ReplacementSupplyRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPartyRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SoldBillRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Replacement management (RET-07, /returns/replacements). Goods a customer returned are replaced in kind instead of a credit note.
 * Reading needs {@code returns.replacement.view}; every change needs {@code returns.replacement.manage}
 * (both checked on the controller). Tenant from the token only.
 *
 * <p>Rules this task set itself (R-70, builder's rules, Prakalya to confirm): a replacement is numbered from the branch's RPL series,
 * belongs to one customer and the branch of the returns it names, and promises quantities of lines of that customer's sales returns
 * (draft or posted, not cancelled); the quantity promised on live replacements never exceeds the quantity returned, so one return is
 * replaced or credited, not both. Goods go out on a posted invoice of the same customer whose lines are marked replacement (WHS-15);
 * recording that invoice here uses up its replacement quantity of the item, so one invoice line is never counted twice. A replacement
 * is FULFILLED when every line is fully replaced; it is cancelled with a reason while nothing has been supplied. It moves no stock and
 * no money: the replacement invoice does (stock ledger, GST).
 */
@Service
public class ReplacementService {

    private static final String DOC_TYPE = "RPL";
    private static final int MIN_SEARCH = 2;

    private final ReplacementRepository replacements;
    private final ReplacementSupplyRepository supplies;
    private final SoldBillRepository bills;
    private final ReturnPlaceRepository places;
    private final ReturnPartyRepository parties;
    private final ReplacementMapper mapper;
    private final CustomerLookup customers;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final AuditRecorder audit;
    private final Clock clock;
    private final int maxLines;

    ReplacementService(ReplacementRepository replacements, ReplacementSupplyRepository supplies,
            SoldBillRepository bills, ReturnPlaceRepository places, ReturnPartyRepository parties, ReplacementMapper mapper,
            CustomerLookup customers, ReturnBranches branches, BranchFiscalYear years, NumberSeriesFacade numbers, AuditRecorder audit,
            Clock clock, @Value("${meno.returns.replacement.max-lines:50}") int maxLines) {
        this.replacements = replacements;
        this.supplies = supplies;
        this.bills = bills;
        this.places = places;
        this.parties = parties;
        this.mapper = mapper;
        this.customers = customers;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.audit = audit;
        this.clock = clock;
        this.maxLines = maxLines;
    }

    private static MarunthagamException err(ErrorKind status, String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(status, code, message);
        return field == null ? e : e.setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return err(ErrorKind.NOT_FOUND, "RETURNS_REPLACEMENT_NOT_FOUND", "This replacement doesn't exist.", null);
    }

    @Transactional(readOnly = true)
    public ReplacementOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        return new ReplacementOptionsResponse(branches.usable(tenantId).stream().map(mapper::toBranch).toList(),
                ReplacementRules.STATUSES, maxLines, ReplacementRules.NOTES_MAX, ReplacementRules.REASON_MAX,
                LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public ReplacementPageResponse list(String status, UUID customerId, String text, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String st = ReplacementRules.status(status);
        if (st != null && !"ALL".equals(st) && !ReplacementRules.STATUSES.contains(st)) {
            throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_STATUS_INVALID", "Choose open, fulfilled, cancelled or all.", "status");
        }
        String search = ReplacementRules.clean(text);
        if (search != null && search.length() < MIN_SEARCH) {
            throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_SEARCH_TOO_SHORT", "Type at least 2 letters to search.", "q");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.", "from");
        }
        ReplacementStatus wanted = st == null || "ALL".equals(st) ? null : ReplacementStatus.valueOf(st);
        Page<Replacement> found = replacements.findAll(ReplacementSpecifications.matching(tenantId,
                new ReplacementSpecifications.Filter(wanted, customerId, search, from, to)), Paging.at(page, size));
        Map<UUID, ReplacementRepository.LineTotals> totals = found.isEmpty() ? Map.of()
                : replacements.lineTotals(tenantId, found.map(Replacement::getId).getContent()).stream()
                        .collect(Collectors.toMap(ReplacementRepository.LineTotals::getId, Function.identity()));
        return new ReplacementPageResponse(found.map(r -> mapper.toRow(r, totals.get(r.getId()), age(r))).getContent(),
                mapper.toSummary(replacements.counts(tenantId)), page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public ReplacementDetailResponse get(UUID id) {
        return detail(withLines(TenantContext.requireTenantId(), id));
    }

    private Replacement withLines(UUID tenantId, UUID id) {
        return replacements.findWithLines(tenantId, id).orElseThrow(ReplacementService::notFound);
    }

    private long age(Replacement r) {
        return ChronoUnit.DAYS.between(r.getDocDate(), LocalDate.now(clock));
    }

    private ReplacementDetailResponse detail(Replacement r) {
        UUID tenantId = r.getTenantId();
        Map<UUID, ReplacementRepository.ReturnOfLine> origins = replacements.returnsOf(tenantId,
                r.getLines().stream().map(ReplacementLine::getReturnLineId).toList()).stream()
                .collect(Collectors.toMap(ReplacementRepository.ReturnOfLine::getReturnLineId, Function.identity()));
        return mapper.toDetail(r, age(r),
                r.getLines().stream().map(l -> mapper.toLine(l, origins.get(l.getReturnLineId()))).toList(),
                supplies.findByTenantIdAndReplacementIdOrderByCreatedAtAscIdAsc(tenantId, r.getId()).stream()
                        .map(mapper::toSupply).toList());
    }

    /** The customer's returned lines that still have something left to promise. */
    @Transactional(readOnly = true)
    public List<ReplacementReturnLineResponse> returnLines(UUID customerId) {
        UUID tenantId = TenantContext.requireTenantId();
        activeCustomer(tenantId, customerId, false);
        return replacements.returnable(tenantId, customerId).stream()
                .filter(line -> line.getQty().compareTo(line.getPromised()) > 0).map(mapper::toReturnLine).toList();
    }

    /** Posted invoices of the customer with replacement quantity still free for the open lines of this replacement. */
    @Transactional(readOnly = true)
    public List<ReplacementInvoiceResponse> invoices(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        Replacement r = withLines(tenantId, id);
        List<UUID> items = r.getLines().stream().filter(l -> l.getRemaining().signum() > 0)
                .map(ReplacementLine::getItemId).distinct().toList();
        if (items.isEmpty() || r.getStatus() != ReplacementStatus.OPEN) {
            return List.of();
        }
        Map<UUID, List<ReplacementRepository.Capacity>> byInvoice = replacements
                .capacity(tenantId, r.getCustomer().getId(), items).stream()
                .filter(c -> c.getFlagged().compareTo(c.getUsed()) > 0)
                .collect(Collectors.groupingBy(ReplacementRepository.Capacity::getInvoiceId, LinkedHashMap::new,
                        Collectors.toList()));
        return byInvoice.values().stream().map(free -> new ReplacementInvoiceResponse(free.get(0).getInvoiceId(),
                free.get(0).getInvoiceNo(), free.get(0).getInvoiceDate(),
                free.stream().map(mapper::toInvoiceItem).toList())).toList();
    }

    private CustomerLookup.CustomerRef activeCustomer(UUID tenantId, UUID customerId, boolean mustBeActive) {
        if (customerId == null) {
            throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_CUSTOMER_REQUIRED", "Choose the customer.", "customerId");
        }
        CustomerLookup.CustomerRef c = customers.find(tenantId, customerId).orElseThrow(() -> err(ErrorKind.NOT_FOUND, "RETURNS_REPLACEMENT_CUSTOMER_NOT_FOUND", "This customer doesn't exist.", "customerId"));
        if (mustBeActive && (!c.active() || c.merged())) {
            throw err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_CUSTOMER_INACTIVE", "This customer is inactive. Reactivate them first.", "customerId");
        }
        return c;
    }

    @Transactional
    public ReplacementCreatedResponse create(ReplacementCreateRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            replacements.lock("replacement:" + tenantId + ":" + idempotencyKey);
            Replacement earlier = replacements.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, cmd);
            }
        }
        String notes = ReplacementRules.clean(cmd.notes());
        if (notes != null && notes.length() > ReplacementRules.NOTES_MAX) {
            throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_NOTES_INVALID", "Notes can be up to " + ReplacementRules.NOTES_MAX + " characters.", "notes");
        }
        activeCustomer(tenantId, cmd.customerId(), true);
        List<ReplacementLineRequest> wanted = cmd.lines();
        if (wanted == null || wanted.isEmpty()) {
            throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_LINES_REQUIRED", "Choose at least one returned line to replace.", "lines");
        }
        if (wanted.size() > maxLines) {
            throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_TOO_MANY_LINES", "A replacement can have at most " + maxLines + " lines.", "lines");
        }
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < wanted.size(); i++) {
            ReplacementLineRequest l = wanted.get(i);
            if (l == null || l.returnLineId() == null) {
                throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_LINE_REQUIRED", "Choose the returned line.", "lines[" + i + "].returnLineId");
            }
            if (!seen.add(l.returnLineId())) {
                throw err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_DUPLICATE_LINE", "This returned line is already on the replacement. Change its quantity instead.", "lines[" + i + "].returnLineId");
            }
            if (ReplacementRules.qty(l.qty()) == null) {
                throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_QTY_INVALID", "Enter a quantity above 0 with up to 4 decimals.", "lines[" + i + "].qty");
            }
        }
        // Locked before the promised quantities are read, so two promises for the same return wait for each other.
        replacements.lockReturnLines(tenantId, seen);
        Map<UUID, ReplacementRepository.Returnable> found = replacements.returnable(tenantId, cmd.customerId()).stream()
                .filter(line -> seen.contains(line.getReturnLineId()))
                .collect(Collectors.toMap(ReplacementRepository.Returnable::getReturnLineId, Function.identity()));
        List<Replacement.LineContent> rows = new ArrayList<>();
        UUID branchId = null;
        for (int i = 0; i < wanted.size(); i++) {
            ReplacementLineRequest l = wanted.get(i);
            ReplacementRepository.Returnable r = found.get(l.returnLineId());
            if (r == null) {
                throw err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_LINE_NOT_RETURNED", "This line is not on a return of this customer.", "lines[" + i + "].returnLineId");
            }
            BigDecimal qty = ReplacementRules.qty(l.qty());
            BigDecimal left = r.getQty().subtract(r.getPromised());
            if (qty.compareTo(left) > 0) {
                throw err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_QTY_EXCEEDS_RETURNED", "Only " + AmountText.plain(left) + " of " + r.getItemName() + " on return " + r.getReturnNo() + " is left to replace.", "lines[" + i + "].qty");
            }
            if (branchId != null && !branchId.equals(r.getBranchId())) {
                throw err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_BRANCH_MIX", "Returns of different branches can't be on one replacement. Make one per branch.", "lines[" + i + "].returnLineId");
            }
            branchId = r.getBranchId();
            rows.add(new Replacement.LineContent(r.getReturnLineId(), r.getItemId(), r.getItemName(), qty));
        }
        UUID branch = branchId;
        BranchSummary usable = branches.usable(tenantId).stream().filter(b -> b.id().equals(branch)).findFirst()
                .orElseThrow(() -> err(ErrorKind.FORBIDDEN, "RETURNS_REPLACEMENT_BRANCH_FORBIDDEN", "You don't work at the branch of these returns.", "lines"));
        LocalDate today = LocalDate.now(clock);
        UUID fyId = years.on(branch, today).orElseThrow(() -> err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books.", null)).id();
        String docNo = numbers.next(branch, DOC_TYPE, fyId, null).number();
        Replacement made = replacements.saveAndFlush(new Replacement(tenantId, new Replacement.Header(
                places.getReferenceById(branch), new NoteNumber(fyId, docNo, today),
                parties.getReferenceById(cmd.customerId()), notes), rows, idempotencyKey, userId, clock.instant()));
        ReplacementDetailResponse d = detail(made);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.REPLACEMENT, made.getId(), "Replacement " + docNo + " for " + d.customerName() + " at " + usable.name() + ", " + rows.size() + " lines")
                .after(Map.of("docNo", docNo, "customer", d.customerName(), "lines", rows.size(), "qtyDue", d.qtyDue())));
        return new ReplacementCreatedResponse(d, false);
    }

    private ReplacementCreatedResponse replay(Replacement earlier, ReplacementCreateRequest cmd) {
        if (!earlier.getCustomer().getId().equals(cmd.customerId()) || cmd.lines() == null
                || earlier.getLines().size() != cmd.lines().size()) {
            throw err(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH", "This request was already used for a different replacement.", null);
        }
        return new ReplacementCreatedResponse(detail(earlier), true);
    }

    /** Locks it first, then reads its lines: they are the newest, and nobody else can change them until this is done. */
    private Replacement locked(UUID tenantId, UUID id, long version) {
        Replacement r = replacements.findForUpdate(tenantId, id).orElseThrow(ReplacementService::notFound);
        if (version != r.getVersion()) {
            throw err(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.", null);
        }
        if (r.getStatus() != ReplacementStatus.OPEN) {
            throw err(ErrorKind.CONFLICT, "RETURNS_REPLACEMENT_NOT_OPEN", "Only an open replacement can be changed.", null);
        }
        return withLines(tenantId, id);
    }

    /** Records the posted invoice the replacement goods went out on and what was supplied from it, line by line. */
    @Transactional
    public ReplacementDetailResponse supply(UUID id, ReplacementSupplyRequest cmd, long version) {
        UUID invoiceId = cmd.invoiceId();
        List<ReplacementSupplyLineRequest> supplied = cmd.lines();
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Replacement r = locked(tenantId, id, version);
        if (invoiceId == null) {
            throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_INVOICE_REQUIRED", "Choose the invoice the goods went out on.", "invoiceId");
        }
        if (supplied == null || supplied.isEmpty()) {
            throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_LINES_REQUIRED", "Enter the quantity supplied for at least one line.", "lines");
        }
        Map<UUID, ReplacementLine> lines = r.getLines().stream().collect(Collectors.toMap(ReplacementLine::getId, Function.identity()));
        replacements.lockInvoice(tenantId, invoiceId);
        Map<UUID, ReplacementRepository.Capacity> cap = replacements.capacityOn(invoiceId, tenantId, r.getCustomer().getId(),
                r.getLines().stream().map(ReplacementLine::getItemId).distinct().toList()).stream()
                .collect(Collectors.toMap(ReplacementRepository.Capacity::getItemId, Function.identity()));
        if (cap.isEmpty()) {
            // Not a posted invoice of this customer, or none of its replacement lines is an item of this replacement.
            throw err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_INVOICE_INVALID", "This must be a posted invoice of the same customer with replacement lines.", "invoiceId");
        }
        Map<UUID, BigDecimal> usedNow = new HashMap<>();
        Set<UUID> seen = new HashSet<>();
        LocalDate today = LocalDate.now(clock);
        int count = 0;
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < supplied.size(); i++) {
            ReplacementSupplyLineRequest s = supplied.get(i);
            String path = "lines[" + i + "]";
            ReplacementLine line = s == null || s.lineId() == null ? null : lines.get(s.lineId());
            if (line == null) {
                throw err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_LINE_NOT_FOUND", "This line is not on the replacement.", path + ".lineId");
            }
            if (!seen.add(line.getId())) {
                throw err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_DUPLICATE_LINE", "This line is already listed. Change its quantity instead.", path + ".lineId");
            }
            BigDecimal qty = ReplacementRules.qty(s.qty());
            if (qty == null) {
                throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_QTY_INVALID", "Enter a quantity above 0 with up to 4 decimals.", path + ".qty");
            }
            BigDecimal left = line.getRemaining();
            if (qty.compareTo(left) > 0) {
                throw err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_QTY_EXCEEDS_DUE", "Only " + AmountText.plain(left) + " of " + line.getItemName() + " is still to replace.", path + ".qty");
            }
            ReplacementRepository.Capacity c = cap.get(line.getItemId());
            BigDecimal free = c == null ? BigDecimal.ZERO : c.getFlagged().subtract(c.getUsed()).subtract(usedNow.getOrDefault(line.getItemId(), BigDecimal.ZERO));
            if (qty.compareTo(free) > 0) {
                throw err(ErrorKind.RULE_VIOLATION, "RETURNS_REPLACEMENT_QTY_EXCEEDS_INVOICE", "That invoice has only " + AmountText.plain(free.max(BigDecimal.ZERO)) + " of " + line.getItemName() + " marked as replacement still free.", path + ".qty");
            }
            usedNow.merge(line.getItemId(), qty, BigDecimal::add);
            line.supply(qty, userId, clock.instant());
            supplies.save(new ReplacementSupply(line, bills.getReferenceById(invoiceId), qty, today, userId, clock.instant()));
            total = total.add(qty);
            count++;
        }
        r.supplied(userId, clock.instant());
        replacements.flush();
        ReplacementDetailResponse after = detail(r);
        boolean done = r.getStatus() == ReplacementStatus.FULFILLED;
        String invoiceNo = after.supplies().stream().filter(x -> x.invoiceId().equals(invoiceId)).map(ReplacementSupplyResponse::invoiceNo).findFirst().orElse("");
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.REPLACEMENT, id, "Recorded " + AmountText.plain(total) + " units supplied on invoice " + invoiceNo + " against replacement " + r.getDocNo() + (done ? "; fulfilled" : ""))
                .after(Map.of("status", after.status(), "replaced", after.qtyReplaced(), "lines", count)));
        return after;
    }

    @Transactional
    public ReplacementDetailResponse cancel(UUID id, String reasonText, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Replacement r = locked(tenantId, id, version);
        String reason = ReplacementRules.clean(reasonText);
        if (reason == null || reason.length() > ReplacementRules.REASON_MAX) {
            throw err(ErrorKind.INVALID, "RETURNS_REPLACEMENT_REASON_INVALID", "Say why, in up to " + ReplacementRules.REASON_MAX + " characters.", "reason");
        }
        if (supplies.existsByTenantIdAndReplacementId(tenantId, id)) {
            throw err(ErrorKind.CONFLICT, "RETURNS_REPLACEMENT_NOT_CANCELLABLE", "Goods have already been supplied against this replacement, so it can't be cancelled.", null);
        }
        r.cancel(reason, TenantContext.userId().orElse(null), clock.instant());
        replacements.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.REPLACEMENT, id, "Cancelled replacement " + r.getDocNo()).after(Map.of("status", "CANCELLED", "reason", reason)));
        return detail(r);
    }
}

package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.sales.domain.CounterBill;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillRules;
import com.setupsworks.marunthagam.modules.sales.domain.Quotation;
import com.setupsworks.marunthagam.modules.sales.domain.Quotation.Status;
import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;
import com.setupsworks.marunthagam.modules.sales.dto.request.QuotationCancelRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.QuotationConvertRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.QuotationCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.QuotationLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosBillResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosQuoteResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationBranchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationConvertedResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationPageResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.QuotationMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.QuotationRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quotations / estimates (POS-19). A quotation is a priced offer: it is priced and taxed by the counter bill's own engine when made (a
 * snapshot of price, discount and GST), stands until a date, reserves no stock and is not a tax document. It is never edited (cancel
 * and make another). Converting it posts a real POS bill with the same medicines, quantities, discounts and customer, at today's price,
 * tax and stock (so the bill can differ from the quotation) and the payments given at conversion, then closes the quotation with
 * the bill's number. Needs sales.quotation.view; making, cancelling and converting need sales.quotation.manage (and the bill itself
 * sales.bill.create). Builder's rules, confidence C.
 */
@Service
public class QuotationService {

    private static final String MANAGE = "sales.quotation.manage";
    private static final String SERIES = "QT";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int NOTES_MAX = 300;
    private static final int REASON_MAX = 200;
    private static final List<String> STATUSES = List.of("OPEN", "EXPIRED", "CONVERTED", "CANCELLED");

    private final QuotationRepository quotations;
    private final QuotationMapper mapper;
    private final SaleReferences references;
    private final QuotationProperties properties;
    private final PosBillService pos;
    private final CustomerLookup customers;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    QuotationService(QuotationRepository quotations, QuotationMapper mapper, SaleReferences references, QuotationProperties properties, PosBillService pos, CustomerLookup customers, BranchDirectory branches, BranchAccess branchAccess, BranchFiscalYear years,
            NumberSeriesFacade numbers, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.quotations = quotations;
        this.mapper = mapper;
        this.references = references;
        this.properties = properties;
        this.pos = pos;
        this.customers = customers;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private Set<UUID> mine(UUID tenantId) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public QuotationOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        return new QuotationOptionsResponse(branches.branches(tenantId).stream().filter(b -> mine.contains(b.id())).map(b -> new QuotationBranchResponse(b.id(), b.name())).toList(), STATUSES, properties.defaultValidityDays(),
                properties.maxValidityDays(), properties.maxLines(), NOTES_MAX, REASON_MAX, permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public QuotationPageResponse list(String status, UUID branchId, String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !STATUSES.contains(st)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_QUOTATION_STATUS_INVALID", "Status must be one of " + String.join(", ", STATUSES) + " or ALL.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_QUOTATION_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        Set<UUID> mine = mine(tenantId);
        if (branchId != null && !mine.contains(branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_QUOTATION_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        Page<Quotation> found = quotations.search(tenantId, branchId != null ? Set.of(branchId) : mine, search.isEmpty() ? "%" : SearchText.contains(search),
                st == null ? STATUSES : List.of(st), today(), Paging.at(page, size));
        return new QuotationPageResponse(found.map(x -> mapper.toSummary(x, status(x))).getContent(), page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public QuotationDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(find(tenantId, id));
    }

    /** What a quotation being typed comes to: the counter engine's own figures, as {@link #create} would keep them. Saves nothing. */
    @Transactional(readOnly = true)
    public PosQuoteResponse quote(QuotationCreateRequest cmd) {
        UUID tenantId = TenantContext.requireTenantId();
        requireLines(cmd);
        UUID branchId = usableBranch(tenantId, cmd.branchId());
        UUID partyId = cmd.partyId() == null ? null : activeCustomer(tenantId, cmd.partyId()).id();
        return pos.quote(pos.withEarliestBatches(toBill(branchId, partyId, null, cmd.billDiscountPct(), cmd.lines())), null);
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public QuotationDetailResponse create(QuotationCreateRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            // The same key sent twice at the same moment waits here, then gets the quotation the first one made.
            quotations.lockKey("quotation:" + tenantId + ":" + idempotencyKey);
            Quotation earlier = quotations.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return detail(earlier);
            }
        }
        requireLines(cmd);
        UUID branchId = usableBranch(tenantId, cmd.branchId());
        CustomerRef customer = cmd.partyId() == null ? null : activeCustomer(tenantId, cmd.partyId());
        String customerName = customer != null ? customer.name() : HeldBillRules.text(cmd.customerName(), HeldBillRules.CUSTOMER_NAME_MAX, "SALES_QUOTATION_CUSTOMER_NAME_INVALID", "customerName", "customer name");
        String notes = HeldBillRules.text(cmd.notes(), NOTES_MAX, "SALES_QUOTATION_NOTES_INVALID", "notes", "notes");
        LocalDate today = today();
        LocalDate validUntil = cmd.validUntil() == null ? today.plusDays(properties.defaultValidityDays()) : cmd.validUntil();
        if (validUntil.isBefore(today) || ChronoUnit.DAYS.between(today, validUntil) > properties.maxValidityDays()) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_QUOTATION_VALIDITY_INVALID", "Pick a date from today up to " + properties.maxValidityDays() + " days ahead.").setProperty("field", "validUntil");
        }
        // Priced and taxed by the counter bill's engine (refuses an unknown medicine, a bad quantity or a discount over the limit with the POS's own messages).
        PosQuoteResponse quote = pos.quote(pos.withEarliestBatches(toBill(branchId, cmd.partyId(), customerName, cmd.billDiscountPct(), cmd.lines())), null);
        UUID fyId = years.on(branchId, today).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_QUOTATION_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(branchId, SERIES, fyId, null).number();
        var t = quote.totals();
        List<Quotation.Line> lines = quote.lines().stream().map(l -> new Quotation.Line(l.itemId(), l.itemName(), l.packLabel(), l.hsnCode(), n(l.qty()), n(l.looseQty()),
                n(l.mrp()), n(l.rate()), n(l.discountPct()), n(l.gstRate()), n(l.taxable()), n(l.gst()).add(n(l.cess())), n(l.total()))).toList();
        Quotation.Totals totals = new Quotation.Totals(n(t.subTotal()), n(t.itemDiscount()).add(n(t.billDiscount())), n(t.taxable()),
                n(t.cgst()).add(n(t.sgst())).add(n(t.igst())).add(n(t.cess())), n(t.roundOff()), n(t.grandTotal()));
        Quotation saved = quotations.saveAndFlush(new Quotation(tenantId, new Quotation.Number(references.of(SaleBranch.class, branchId), fyId, docNo, today, idempotencyKey),
                new Quotation.Content(validUntil, customer == null ? null : customer.id(), customerName, notes, n(cmd.billDiscountPct()), totals, lines), userId, clock.instant()));
        QuotationDetailResponse made = detail(saved);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.QUOTATION, saved.getId(), "Quotation " + docNo + (customerName == null ? "" : " for " + customerName) + ", total " + made.grandTotal()));
        return made;
    }

    @Transactional
    public QuotationDetailResponse cancel(UUID id, QuotationCancelRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Quotation h = visible(tenantId, quotations.findForUpdate(tenantId, id));
        if (h.getStatus() != Status.OPEN) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_QUOTATION_NOT_OPEN", "Only an open quotation can be cancelled. This one is " + h.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        checkVersion(h, version);
        String reason = in.reason() == null ? "" : in.reason().trim().replaceAll("\\s+", " ");
        if (reason.length() < 3 || reason.length() > REASON_MAX || reason.chars().anyMatch(Character::isISOControl)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_QUOTATION_REASON_INVALID", "Give a reason of 3 to " + REASON_MAX + " characters.").setProperty("field", "reason");
        }
        h.cancel(reason, TenantContext.userId().orElse(null), clock.instant());
        quotations.flush();
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.QUOTATION, id, "Cancelled quotation " + h.getDocNo() + ": " + reason));
        return detail(h);
    }

    /** Posts a POS bill from the quotation (today's price, tax and stock) with the given payments and closes the quotation. */
    @Transactional
    public QuotationConvertedResponse convert(UUID id, QuotationConvertRequest in, UUID billKey, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Quotation h = visible(tenantId, quotations.findForUpdate(tenantId, id));
        if (h.getStatus() != Status.OPEN) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_QUOTATION_NOT_OPEN", "Only an open quotation can be converted. This one is " + h.getStatus().name().toLowerCase(Locale.ROOT)
                    + (h.getConvertedDocNo() == null ? "." : " into bill " + h.getConvertedDocNo() + "."));
        }
        checkVersion(h, version);
        if (h.getValidUntil().isBefore(today())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_QUOTATION_EXPIRED", "This quotation expired on " + h.getValidUntil() + ". Make a new one.");
        }
        if (billKey == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMMON_IDEMPOTENCY_KEY_REQUIRED", "Send an Idempotency-Key so a retry can't bill twice.");
        }
        List<CounterBill.Payment> payments = in.payments() == null ? List.of() : in.payments().stream()
                .map(p -> new CounterBill.Payment(p.tender(), p.amount(), p.reference(), p.terminalId())).toList();
        CounterBill bill = CounterBill.ofQuotation(h.getBranchId(), h.getPartyId(), h.getPartyId() == null ? h.getCustomerName() : null, orNull(h.getBillDiscountPct()),
                h.getLines().stream().map(l -> new CounterBill.Line(l.getItemId(), null, orNull(l.getQty()), orNull(l.getLooseQty()), orNull(l.getDiscountPct()), null, null)).toList(), payments);
        PosBillResponse posted = pos.post(pos.withEarliestBatches(bill).withSafetyConfirmed(in.safetyConfirmed()), billKey);
        h.convert(posted.id(), posted.docNo(), TenantContext.userId().orElse(null), clock.instant());
        quotations.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.QUOTATION, id, "Converted quotation " + h.getDocNo() + " to bill " + posted.docNo()));
        boolean changed = new BigDecimal(posted.grandTotal()).compareTo(h.getGrandTotal()) != 0;
        return new QuotationConvertedResponse(detail(h), posted.id(), posted.docNo(), posted.grandTotal(), changed);
    }

    // ------------------------------------------------------------------ helpers

    private CounterBill toBill(UUID branchId, UUID partyId, String customerName, String billDiscountPct, List<QuotationLineRequest> lines) {
        return CounterBill.ofQuotation(branchId, partyId, partyId == null ? customerName : null, billDiscountPct == null || billDiscountPct.isBlank() ? null : billDiscountPct,
                lines.stream().map(l -> new CounterBill.Line(l.itemId(), null, l.qty(), l.looseQty(), l.discountPct(), null, null)).toList(), List.of());
    }

    private void requireLines(QuotationCreateRequest cmd) {
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_QUOTATION_LINES_REQUIRED", "Add at least one medicine to the quotation.").setProperty("field", "lines");
        }
        if (cmd.lines().size() > properties.maxLines()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_QUOTATION_TOO_MANY_LINES", "A quotation can have up to " + properties.maxLines() + " lines.").setProperty("field", "lines");
        }
    }

    private CustomerRef activeCustomer(UUID tenantId, UUID partyId) {
        CustomerRef customer = customers.find(tenantId, partyId).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_QUOTATION_PARTY_NOT_FOUND",
                "This customer doesn't exist.").setProperty("field", "partyId"));
        if (!customer.active()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_QUOTATION_PARTY_INACTIVE", customer.name() + " is not active.").setProperty("field", "partyId");
        }
        return customer;
    }

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        Set<UUID> mine = mine(tenantId);
        if (wanted == null && mine.size() == 1) {
            return mine.iterator().next();
        }
        if (wanted == null || !mine.contains(wanted)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_QUOTATION_BRANCH_INVALID", "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        return wanted;
    }

    private Quotation find(UUID tenantId, UUID id) {
        return visible(tenantId, quotations.findByTenantIdAndId(tenantId, id));
    }

    private Quotation visible(UUID tenantId, Optional<Quotation> found) {
        return found.filter(q -> mine(tenantId).contains(q.getBranchId()))
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_QUOTATION_NOT_FOUND", "This quotation doesn't exist."));
    }

    private static void checkVersion(Quotation h, long version) {
        if (h.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private String status(Quotation h) {
        return h.expired(today()) ? "EXPIRED" : h.getStatus().name();
    }

    private QuotationDetailResponse detail(Quotation h) {
        return mapper.toDetail(h, status(h));
    }

    private static BigDecimal n(String v) {
        return v == null || v.isBlank() ? BigDecimal.ZERO : new BigDecimal(v);
    }

    /** A zero is sent as nothing, as the counter does (a loose quantity of 0 would be a loose sale). */
    private static String orNull(BigDecimal v) {
        return v.signum() == 0 ? null : SalesText.plain(v);
    }
}

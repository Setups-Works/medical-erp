package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.sales.domain.PeriodFigures;
import com.setupsworks.marunthagam.modules.sales.domain.SaleItem;
import com.setupsworks.marunthagam.modules.sales.domain.SaleParty;
import com.setupsworks.marunthagam.modules.sales.domain.SubStockist;
import com.setupsworks.marunthagam.modules.sales.domain.SubStockistRules;
import com.setupsworks.marunthagam.modules.sales.domain.SubStockistSale;
import com.setupsworks.marunthagam.modules.sales.domain.SubStockistSettlement;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistCancelRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistSaleLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistSaleRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistSettleRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SubStockistUpdateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistClaimResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistHoldingResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSalePageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSaleResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSettlementPreviewResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSettlementResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SubStockistSupplyPageResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.mapper.SubStockistMapper;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistRepository.ClaimFigures;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistRepository.Holding;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistRepository.Supply;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistSaleRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SubStockistSettlementRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sub-stockist accounting (/wholesale/sub-stockists, WHS-18). Stock is sent on ordinary posted wholesale bills and claims
 * are ordinary customer claims; this service keeps the arrangement, the secondary sales the sub-stockist reports and the
 * settlements. They can report no more of a medicine than they hold. A settlement pays the agreed commission on the
 * period's secondary sales (recording the credit note that paid it) and lists the claims already credited; it posts
 * nothing itself. A period with an open claim, or overlapping a settled one, can't be settled, and a settled period's
 * sales can't be added to or cancelled.
 */
@Service
public class SubStockistService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    /** {@code replayed}: an earlier call with the same Idempotency-Key made it. */
    public record Made<T>(T value, boolean replayed) {
    }

    private final SubStockistRepository subStockists;
    private final SubStockistSaleRepository sales;
    private final SubStockistSettlementRepository settlements;
    private final SubStockistMapper mapper;
    private final SaleReferences references;
    private final CustomerLookup customers;
    private final AuditRecorder audit;
    private final Clock clock;

    SubStockistService(SubStockistRepository subStockists, SubStockistSaleRepository sales,
            SubStockistSettlementRepository settlements, SubStockistMapper mapper, SaleReferences references,
            CustomerLookup customers, AuditRecorder audit, Clock clock) {
        this.subStockists = subStockists;
        this.sales = sales;
        this.settlements = settlements;
        this.mapper = mapper;
        this.references = references;
        this.customers = customers;
        this.audit = audit;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- the arrangement

    @Transactional(readOnly = true)
    public SubStockistPageResponse list(Boolean active, String q, int page, int size) {
        String search = blankToNull(q);
        Page<SubStockist> found = subStockists.search(TenantContext.requireTenantId(),
                active == null ? List.of(true, false) : List.of(active), search == null ? "%" : SearchText.contains(search),
                Paging.at(page, size));
        return new SubStockistPageResponse(found.map(mapper::toResponse).getContent(), page, size, found.getTotalElements(),
                found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public SubStockistResponse get(UUID id) {
        return mapper.toResponse(find(TenantContext.requireTenantId(), id));
    }

    @Transactional
    public SubStockistResponse create(SubStockistCreateRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        boolean wholesale = customers.find(tenantId, in.customerId()).map(c -> c.active() && !c.merged()).orElse(false)
                && !customers.isRetail(tenantId, in.customerId());
        if (!wholesale) {
            throw invalid("SUBSTOCKIST_CUSTOMER_INVALID", "Choose an active retailer.", "customerId");
        }
        SubStockist made = new SubStockist(tenantId, references.of(SaleParty.class, in.customerId()),
                terms(in.startDate(), in.commissionPercent(), in.territory(), in.notes(), true), userId(), clock.instant());
        try {
            subStockists.saveAndFlush(made);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uq_sub_stockist_party")) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "SUBSTOCKIST_DUPLICATE", "This retailer is already a sub-stockist.");
            }
            throw e;
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUB_STOCKIST, made.getId(), "Added sub-stockist " + made.getName())
                .after(snapshot(made)));
        return mapper.toResponse(made);
    }

    @Transactional
    public SubStockistResponse update(UUID id, SubStockistUpdateRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SubStockist owner = hold(tenantId, id);
        requireVersion(owner.getVersion(), version);
        SubStockist.Terms next = terms(in.startDate(), in.commissionPercent(), in.territory(), in.notes(), in.active());
        Optional<LocalDate> first = firstActivity(tenantId, id);
        if (first.isPresent() && next.startDate().isAfter(first.get())) {
            throw invalid("SUBSTOCKIST_START_INVALID", "There are sales or settlements from " + first.get()
                    + ". The start date can't be after that.", "startDate");
        }
        Map<String, Object> before = snapshot(owner);
        owner.change(next, userId(), clock.instant());
        subStockists.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUB_STOCKIST, id, "Changed sub-stockist " + owner.getName())
                .before(before).after(snapshot(owner)));
        return mapper.toResponse(owner);
    }

    /** The earliest secondary sale or settlement still standing. */
    private Optional<LocalDate> firstActivity(UUID tenantId, UUID id) {
        return Stream.concat(sales.firstDay(tenantId, id).stream(), settled(tenantId, id).map(SubStockistSettlement::getFrom))
                .min(Comparator.naturalOrder());
    }

    // ---------------------------------------------------------------- stock, supplies, claims

    @Transactional(readOnly = true)
    public List<SubStockistHoldingResponse> stock(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return holdings(tenantId, find(tenantId, id)).stream().map(mapper::toHolding).toList();
    }

    @Transactional(readOnly = true)
    public SubStockistSupplyPageResponse supplies(UUID id, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        SubStockist owner = find(tenantId, id);
        Page<Supply> found = subStockists.findSupplies(tenantId, owner.getPartyId(), owner.getStartDate(), Paging.at(page, size));
        return new SubStockistSupplyPageResponse(found.map(mapper::toSupply).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public List<SubStockistClaimResponse> claims(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        SubStockist owner = find(tenantId, id);
        return subStockists.findClaims(tenantId, owner.getPartyId(), owner.getStartDate()).stream().map(mapper::toClaim).toList();
    }

    // ---------------------------------------------------------------- secondary sales

    @Transactional(readOnly = true)
    public SubStockistSalePageResponse sales(UUID id, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        find(tenantId, id);
        Page<SubStockistSale> found = sales.findLatest(tenantId, id, Paging.at(page, size));
        return new SubStockistSalePageResponse(found.map(mapper::toSale).getContent(), page, size, found.getTotalElements(),
                found.getTotalPages());
    }

    @Transactional
    public Made<SubStockistSaleResponse> recordSale(UUID id, UUID key, SubStockistSaleRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        requireKey(key);
        SubStockist owner = hold(tenantId, id);
        var earlier = sales.findByTenantIdAndIdempotencyKey(tenantId, key);
        if (earlier.isPresent()) {
            requireSameOwner(earlier.get().getSubStockistId(), id);
            return new Made<>(mapper.toSale(earlier.get()), true);
        }
        if (!owner.isActive()) {
            throw invalid("SUBSTOCKIST_INACTIVE", "This sub-stockist is inactive.", null);
        }
        if (in.docDate().isBefore(owner.getStartDate()) || in.docDate().isAfter(today())) {
            throw invalid("SUBSTOCKIST_DATE_INVALID", "Choose a date from " + owner.getStartDate() + " to today.", "docDate");
        }
        requireUnsettled(tenantId, id, in.docDate());
        String soldTo = blankToNull(in.soldTo());
        if (soldTo == null) {
            throw invalid("SUBSTOCKIST_SOLD_TO_INVALID", "Enter who they sold to.", "soldTo");
        }
        SubStockistSale sale = sales.saveAndFlush(new SubStockistSale(tenantId, id, new SubStockistSale.Content(in.docDate(), soldTo,
                blankToNull(in.reference()), blankToNull(in.notes()), lines(tenantId, owner, in.lines())), key, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUB_STOCKIST_SALE, sale.getId(),
                "Recorded a secondary sale of " + owner.getName()).after(snapshot(sale)));
        return new Made<>(mapper.toSale(sale), false);
    }

    @Transactional
    public SubStockistSaleResponse cancelSale(UUID id, UUID saleId, SubStockistCancelRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SubStockist owner = hold(tenantId, id);
        SubStockistSale sale = sales.findByTenantIdAndSubStockistIdAndId(tenantId, id, saleId)
                .orElseThrow(() -> notFound("SUBSTOCKIST_SALE_NOT_FOUND", "This sale doesn't exist."));
        requireVersion(sale.getVersion(), version);
        if (sale.getStatus() != SubStockistSale.Status.POSTED) {
            throw invalid("SUBSTOCKIST_ALREADY_CANCELLED", "This sale is already cancelled.", null);
        }
        requireUnsettled(tenantId, id, sale.getDocDate());
        Map<String, Object> before = snapshot(sale);
        sale.cancel(reason(in.reason()), userId(), clock.instant());
        sales.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUB_STOCKIST_SALE, saleId,
                "Cancelled a secondary sale of " + owner.getName()).before(before).after(snapshot(sale)));
        return mapper.toSale(sale);
    }

    private List<SubStockistSale.Line> lines(UUID tenantId, SubStockist owner, List<SubStockistSaleLineRequest> asked) {
        if (asked == null || asked.isEmpty() || asked.size() > SubStockistRules.MAX_LINES) {
            throw invalid("SUBSTOCKIST_LINES_INVALID", "Add 1 to " + SubStockistRules.MAX_LINES + " medicines.", "lines");
        }
        Map<UUID, Holding> held = holdings(tenantId, owner).stream().collect(Collectors.toMap(Holding::getItemId, Function.identity()));
        Map<UUID, BigDecimal> taken = new HashMap<>();
        List<SubStockistSale.Line> lines = new ArrayList<>();
        for (int i = 0; i < asked.size(); i++) {
            SubStockistSaleLineRequest a = asked.get(i);
            String at = "lines[" + i + "].";
            BigDecimal qty = SubStockistRules.parse(a.qty(), SubStockistRules.QTY_PATTERN);
            BigDecimal free = blankToNull(a.freeQty()) == null ? BigDecimal.ZERO : SubStockistRules.parse(a.freeQty(), SubStockistRules.QTY_PATTERN);
            BigDecimal rate = SubStockistRules.parse(a.rate(), SubStockistRules.RATE_PATTERN);
            if (qty == null || free == null || qty.add(free).signum() == 0) {
                throw invalid("SUBSTOCKIST_QTY_INVALID", SubStockistRules.QTY_MESSAGE, at + "qty");
            }
            if (rate == null) {
                throw invalid("SUBSTOCKIST_RATE_INVALID", SubStockistRules.RATE_MESSAGE, at + "rate");
            }
            Holding h = held.get(a.itemId());
            if (h == null) {
                throw invalid("SUBSTOCKIST_ITEM_NOT_SUPPLIED", "This medicine wasn't sent to them.", at + "itemId");
            }
            BigDecimal wanted = taken.merge(a.itemId(), qty.add(free), BigDecimal::add);
            if (wanted.compareTo(h.getHeld()) > 0) {
                throw invalid("SUBSTOCKIST_STOCK_SHORT", "They hold only " + qty(h.getHeld()) + " of " + h.getItemName() + ".", at + "qty");
            }
            lines.add(new SubStockistSale.Line(references.of(SaleItem.class, a.itemId()), blankToNull(a.batchNo()), qty, free, rate, SubStockistRules.amount(qty, rate)));
        }
        return lines;
    }

    // ---------------------------------------------------------------- settlements

    @Transactional(readOnly = true)
    public List<SubStockistSettlementResponse> settlements(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        find(tenantId, id);
        return settlements.findLatest(tenantId, id).stream().map(mapper::toSettlement).toList();
    }

    @Transactional(readOnly = true)
    public SubStockistSettlementPreviewResponse preview(UUID id, LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.requireTenantId();
        SubStockist owner = find(tenantId, id);
        requirePeriod(owner, from, to);
        return mapper.toPreview(figures(tenantId, owner, from, to));
    }

    @Transactional
    public Made<SubStockistSettlementResponse> settle(UUID id, UUID key, SubStockistSettleRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        requireKey(key);
        SubStockist owner = hold(tenantId, id);
        var earlier = settlements.findByTenantIdAndIdempotencyKey(tenantId, key);
        if (earlier.isPresent()) {
            requireSameOwner(earlier.get().getSubStockistId(), id);
            return new Made<>(mapper.toSettlement(earlier.get()), true);
        }
        requirePeriod(owner, in.from(), in.to());
        if (settled(tenantId, id).anyMatch(s -> SubStockistRules.overlaps(in.from(), in.to(), s.getFrom(), s.getTo()))) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SUBSTOCKIST_PERIOD_SETTLED", "Part of this period is already settled.");
        }
        PeriodFigures f = figures(tenantId, owner, in.from(), in.to());
        if (f.openClaims() > 0) {
            throw invalid("SUBSTOCKIST_CLAIMS_OPEN", "Resolve, reject or cancel the open claims of this period first.", null);
        }
        String creditNo = blankToNull(in.creditNoteNo());
        LocalDate creditDate = creditNo == null ? null : in.creditNoteDate();
        if (f.commissionAmount().signum() > 0 && creditNo == null) {
            throw invalid("SUBSTOCKIST_CREDIT_REQUIRED", "Enter the number of the credit note that pays the commission.", "creditNoteNo");
        }
        if (creditNo != null && (creditDate == null || creditDate.isBefore(in.from()) || creditDate.isAfter(today()))) {
            throw invalid("SUBSTOCKIST_CREDIT_DATE_INVALID", "Choose the credit note's date, from the first day of the period to today.", "creditNoteDate");
        }
        SubStockistSettlement made = settlements.saveAndFlush(new SubStockistSettlement(tenantId, id, new SubStockistSettlement.Content(
                in.from(), in.to(), f.secondaryValue(), f.commissionPercent(), f.commissionAmount(), f.claimsCount(), f.claimsCredited(),
                creditNo, creditDate, blankToNull(in.notes())), key, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUB_STOCKIST_SETTLEMENT, made.getId(), "Settled with " + owner.getName())
                .after(snapshot(made)));
        return new Made<>(mapper.toSettlement(made), false);
    }

    @Transactional
    public SubStockistSettlementResponse cancelSettlement(UUID id, UUID settlementId, SubStockistCancelRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SubStockist owner = hold(tenantId, id);
        SubStockistSettlement settlement = settlements.findByTenantIdAndSubStockistIdAndId(tenantId, id, settlementId)
                .orElseThrow(() -> notFound("SUBSTOCKIST_SETTLEMENT_NOT_FOUND", "This settlement doesn't exist."));
        requireVersion(settlement.getVersion(), version);
        if (settlement.getStatus() != SubStockistSettlement.Status.SETTLED) {
            throw invalid("SUBSTOCKIST_ALREADY_CANCELLED", "This settlement is already cancelled.", null);
        }
        Map<String, Object> before = snapshot(settlement);
        settlement.cancel(reason(in.reason()), userId(), clock.instant());
        settlements.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUB_STOCKIST_SETTLEMENT, settlementId,
                "Cancelled a settlement with " + owner.getName()).before(before).after(snapshot(settlement)));
        return mapper.toSettlement(settlement);
    }

    /** What settling the period would record. */
    private PeriodFigures figures(UUID tenantId, SubStockist owner, LocalDate from, LocalDate to) {
        BigDecimal value = sales.total(tenantId, owner.getId(), from, to);
        BigDecimal percent = owner.getCommissionPercent() == null ? BigDecimal.ZERO : owner.getCommissionPercent();
        ClaimFigures c = subStockists.claimFigures(tenantId, owner.getPartyId(), from, to);
        return new PeriodFigures(from, to, value, percent, SubStockistRules.commission(value, percent),
                Math.toIntExact(c.getResolved()), c.getCredited(), Math.toIntExact(c.getOpen()));
    }

    // ---------------------------------------------------------------- rules and mapping

    private SubStockist.Terms terms(LocalDate start, String commission, String territory, String notes, boolean active) {
        if (start.isAfter(today())) {
            throw invalid("SUBSTOCKIST_START_INVALID", "The start date can't be in the future.", "startDate");
        }
        BigDecimal percent = null;
        if (blankToNull(commission) != null) {
            percent = SubStockistRules.percent(commission);
            if (percent == null) {
                throw invalid("SUBSTOCKIST_COMMISSION_INVALID", SubStockistRules.PERCENT_MESSAGE, "commissionPercent");
            }
        }
        return new SubStockist.Terms(start, percent, blankToNull(territory), blankToNull(notes), active);
    }

    private void requirePeriod(SubStockist owner, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isBefore(owner.getStartDate()) || to.isBefore(from) || to.isAfter(today())) {
            throw invalid("SUBSTOCKIST_PERIOD_INVALID", "Choose a period from " + owner.getStartDate() + " to today.", "from");
        }
    }

    private void requireUnsettled(UUID tenantId, UUID id, LocalDate date) {
        if (settled(tenantId, id).anyMatch(s -> SubStockistRules.overlaps(date, date, s.getFrom(), s.getTo()))) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SUBSTOCKIST_PERIOD_SETTLED", date + " is already settled. Cancel the settlement first.");
        }
    }

    /** The settlements that still stand. */
    private Stream<SubStockistSettlement> settled(UUID tenantId, UUID id) {
        return settlements.findLatest(tenantId, id).stream().filter(s -> s.getStatus() == SubStockistSettlement.Status.SETTLED);
    }

    private List<Holding> holdings(UUID tenantId, SubStockist owner) {
        return subStockists.findHoldings(tenantId, owner.getId(), owner.getPartyId(), owner.getStartDate());
    }

    private SubStockist find(UUID tenantId, UUID id) {
        return subStockists.findByTenantIdAndId(tenantId, id).orElseThrow(SubStockistService::missing);
    }

    private SubStockist hold(UUID tenantId, UUID id) {
        return subStockists.findForUpdate(tenantId, id).orElseThrow(SubStockistService::missing);
    }

    private static MarunthagamException missing() {
        return notFound("SUBSTOCKIST_NOT_FOUND", "This sub-stockist doesn't exist.");
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static void requireKey(UUID key) {
        if (key == null) {
            throw invalid("COMMON_IDEMPOTENCY_KEY_REQUIRED", "Send an Idempotency-Key with this request.", null);
        }
    }

    private static void requireSameOwner(UUID owner, UUID asked) {
        if (!owner.equals(asked)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_IDEMPOTENCY_KEY_REUSED", "This request key was already used.");
        }
    }

    private static void requireVersion(long version, long asked) {
        if (asked != version) {
            throw conflict();
        }
    }

    private static String reason(String reason) {
        String r = blankToNull(reason);
        if (r == null || r.length() > SubStockistRules.REASON_MAX) {
            throw invalid("SUBSTOCKIST_REASON_INVALID", "Say why, in up to " + SubStockistRules.REASON_MAX + " characters.", "reason");
        }
        return r;
    }

    private static Map<String, Object> snapshot(SubStockist p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", p.getName());
        m.put("startDate", p.getStartDate().toString());
        m.put("commissionPercent", money(p.getCommissionPercent()));
        m.put("territory", p.getTerritory());
        m.put("notes", p.getNotes());
        m.put("active", p.isActive());
        return m;
    }

    private static Map<String, Object> snapshot(SubStockistSale s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", s.getDocDate().toString());
        m.put("soldTo", s.getSoldTo());
        m.put("total", money(s.getTotal()));
        m.put("status", s.getStatus().name());
        m.put("cancelReason", s.getCancelReason());
        m.put("lines", s.getLines().stream().map(l -> l.getItemName() + " " + qty(l.getQty()) + " + " + qty(l.getFreeQty()) + " @ " + money(l.getRate())).toList());
        return m;
    }

    private static Map<String, Object> snapshot(SubStockistSettlement s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("from", s.getFrom().toString());
        m.put("to", s.getTo().toString());
        m.put("secondaryValue", money(s.getSecondaryValue()));
        m.put("commission", money(s.getCommissionAmount()));
        m.put("creditNote", s.getCreditNoteNo());
        m.put("status", s.getStatus().name());
        m.put("cancelReason", s.getCancelReason());
        return m;
    }

    private static String money(BigDecimal v) {
        return SalesText.amount(v);
    }

    private static String qty(BigDecimal v) {
        return SalesText.plain(v);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(ErrorKind.INVALID, code, message);
        return field == null ? e : e.setProperty("field", field);
    }

    private static MarunthagamException notFound(String code, String message) {
        return new MarunthagamException(ErrorKind.NOT_FOUND, code, message);
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }
}

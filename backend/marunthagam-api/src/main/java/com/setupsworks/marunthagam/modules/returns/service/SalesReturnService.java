package com.setupsworks.marunthagam.modules.returns.service;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnActionKey;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnStatus;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnActionResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnBranchResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnExchangeResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnPageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnTotalsResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.AmountText;
import com.setupsworks.marunthagam.modules.returns.mapper.SalesReturnMapper;
import com.setupsworks.marunthagam.modules.returns.repository.NetTotals;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnLabelRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPartyRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnLineRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnSpecifications;
import com.setupsworks.marunthagam.modules.sales.api.ReturnCredits;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales returns (RET-01, POS-12): the history ("Return management", /sales/returns), read side. Draft returns are
 * written by {@link SalesReturnDraftService} and {@link NoBillReturnService}, posted by {@link ReturnPostingService}.
 *
 * <p>Rules this task set itself (Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>All statuses are listed, drafts included (like purchase returns); the status filter narrows to one.</li>
 * <li>The summary covers the whole filtered set, not just the page: {@code returnCount}, {@code netTotal} (POSTED
 * returns only, the value refunded) and {@code draftCount}.</li>
 * <li>Returns of every branch of the tenant are listed, with the branch (no user-branch scoping of reads yet).</li>
 * <li>The search matches the return number, the customer's name and the invoice number.</li>
 * <li>A branch or customer that is not the tenant's is a 404, not an empty list.</li>
 * </ul>
 */
@Service
public class SalesReturnService {

    public static final String MANAGE = "returns.sales.manage";

    static final String REASONS = "sales_return_reason";

    private final SalesReturnRepository returns;
    private final SalesReturnLineRepository lines;
    private final SalesCreditNoteRepository creditNotes;
    private final NetTotals totals;
    private final ReturnPlaceRepository places;
    private final ReturnPartyRepository parties;
    private final LookupLists lookups;
    private final ReturnLabelRepository names;
    private final SalesReturnMapper mapper;
    private final SalesReturnProperties properties;
    private final ReturnCredits credits;
    private final SettingsFacade settings;
    private final ReturnBranches branches;
    private final PermissionChecker permissions;

    SalesReturnService(SalesReturnRepository returns, SalesReturnLineRepository lines,
            SalesCreditNoteRepository creditNotes, NetTotals totals, ReturnPlaceRepository places,
            ReturnPartyRepository parties, LookupLists lookups, ReturnLabelRepository names, SalesReturnMapper mapper,
            SalesReturnProperties properties, ReturnCredits credits, SettingsFacade settings, ReturnBranches branches,
            PermissionChecker permissions) {
        this.returns = returns;
        this.lines = lines;
        this.creditNotes = creditNotes;
        this.totals = totals;
        this.places = places;
        this.parties = parties;
        this.lookups = lookups;
        this.names = names;
        this.mapper = mapper;
        this.properties = properties;
        this.credits = credits;
        this.settings = settings;
        this.branches = branches;
        this.permissions = permissions;
    }

    /** The list filters as the API receives them (all optional). */
    public record Filters(String q, String status, UUID partyId, UUID branchId, String reason, LocalDate from,
            LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public SalesReturnPageResponse list(Filters f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = SalesReturnRules.normaliseSearch(f.q());
        if (SalesReturnRules.searchTooShort(search)) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_SALES_SEARCH_TOO_SHORT",
                    "Type at least " + SalesReturnRules.MIN_SEARCH + " letters to search.").setProperty("field", "q");
        }
        SalesReturnStatus status = null;
        String wantedStatus = SalesReturnRules.blankToNull(f.status());
        if (wantedStatus != null) {
            status = SalesReturnStatus.parse(wantedStatus).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                    "RETURNS_SALES_STATUS_INVALID", "Choose a status from the list.").setProperty("field", "status"));
        }
        if (!SalesReturnRules.rangeValid(f.from(), f.to())) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_SALES_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.").setProperty("field", "from");
        }
        String reason = SalesReturnRules.blankToNull(f.reason());
        if (reason != null && !lookups.contains(REASONS, reason)) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_SALES_REASON_INVALID",
                    "Choose a reason from the list.").setProperty("field", "reason");
        }
        if (f.branchId() != null && !places.existsByTenantIdAndId(tenantId, f.branchId())) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_SALES_BRANCH_NOT_FOUND",
                    "This branch doesn't exist.");
        }
        if (f.partyId() != null && !parties.existsCustomer(tenantId, f.partyId())) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_SALES_CUSTOMER_NOT_FOUND",
                    "This customer doesn't exist.");
        }
        Specification<SalesReturn> filter = SalesReturnSpecifications.matching(tenantId, new SalesReturnSpecifications.Filter(
                status, f.partyId(), f.branchId(), reason, search, f.from(), f.to()));
        NetTotals.Totals sum = totals.of(SalesReturn.class, filter, SalesReturnStatus.POSTED, SalesReturnStatus.DRAFT);
        Page<SalesReturn> found = returns.findAll(filter, Paging.at(page, size));
        Map<String, String> labels = names.of(REASONS);
        Map<UUID, Long> counts = lines.countLines(tenantId, found.map(SalesReturn::getId).getContent()).stream()
                .collect(Collectors.toMap(SalesReturnLineRepository.LineCount::getReturnId,
                        SalesReturnLineRepository.LineCount::getLines));
        return new SalesReturnPageResponse(found.map(r -> mapper.toSummary(r,
                labels.getOrDefault(r.getReasonCode(), r.getReasonCode()), counts.getOrDefault(r.getId(), 0L).intValue()))
                .getContent(), page, size, found.getTotalElements(), found.getTotalPages(),
                new SalesReturnTotalsResponse(sum.count(), AmountText.money(sum.net()), sum.drafts()), actions());
    }

    @Transactional(readOnly = true)
    public SalesReturnDetailResponse get(UUID id) {
        return detail(returns.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(SalesReturnService::notFound));
    }

    /** What the screen shows of a return, with its lines and what is left of an exchange. */
    SalesReturnDetailResponse detail(SalesReturn goods) {
        UUID tenantId = goods.getTenantId();
        return mapper.toDetail(goods, names.of(REASONS).getOrDefault(goods.getReasonCode(), goods.getReasonCode()),
                lines.findByTenantIdAndSalesReturnIdOrderByLineNo(tenantId, goods.getId()),
                goods.getStatus() == SalesReturnStatus.POSTED ? exchange(tenantId, goods.getId()) : null);
    }

    /** The code is as good as cash, so only someone who may make returns sees it. */
    private SalesReturnExchangeResponse exchange(UUID tenantId, UUID returnId) {
        return creditNotes.findExchange(tenantId, returnId).flatMap(note -> credits.ofCreditNote(tenantId, note))
                .map(c -> new SalesReturnExchangeResponse(permissions.has(MANAGE) ? c.code() : null, c.last4(),
                        AmountText.money(c.value()), AmountText.money(c.balance()), c.expiresOn())).orElse(null);
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_SALES_RETURN_NOT_FOUND", "This return isn't there.");
    }

    @Transactional(readOnly = true)
    public SalesReturnOptionsResponse options() {
        return new SalesReturnOptionsResponse(lookups.options(REASONS).stream().map(mapper::toReason).toList(),
                Arrays.stream(SalesReturnStatus.values()).map(Enum::name).toList(),
                Arrays.stream(SalesReturnRules.RestockState.values()).map(Enum::name).toList(),
                properties.maxLines(), properties.invoiceSearchLimit(), SalesReturnRules.NOTES_MAX,
                SalesReturnRules.CANCEL_REASON_MAX,
                lookups.options(RateNoteService.SETTLE_MODES).stream().map(mapper::toSettle).toList(),
                settings.flag(NoBillReturnService.ALLOWED), settings.number(NoBillReturnService.DAYS),
                branches.usable(TenantContext.requireTenantId()).stream().map(b -> new SalesReturnBranchResponse(b.id(), b.name())).toList());
    }

    // ------------------------------------------------------------------ mapping

    private List<SalesReturnActionResponse> actions() {
        boolean canCreate = permissions.has(MANAGE);
        boolean canBill = permissions.has("sales.bill.create");
        return Arrays.stream(SalesReturnActionKey.values()).map(k -> {
            boolean can = canCreate && (k == SalesReturnActionKey.NEW_RETURN || canBill);
            return new SalesReturnActionResponse(k, can, can ? null : k.reason());
        }).toList();
    }
}

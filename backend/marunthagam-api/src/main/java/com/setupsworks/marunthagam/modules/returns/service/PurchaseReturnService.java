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
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturn;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnStatus;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnPageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnSummaryResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.PurchaseReturnMapper;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnRepository;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnSpecifications;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnLabelRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Purchase returns to suppliers (RET-03): the HISTORY ("Supplier returns", /purchase/returns?supplier=[id]). Reading
 * needs {@code returns.purchase.view} (checked on the controller). Tenant from the token only; the list shows the returns of every branch of the
 * tenant (with the branch), newest first. Nothing is written here: posting a return (stock OUT, debit note, supplier
 * ledger) is the Purchase return page, so until that exists the list is empty outside tests.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; also in the module AGENTS.md): the statuses are DRAFT, POSTED,
 * CANCELLED; the reasons are the platform list {@code purchase_return_reason} (expired, breakage, short-dated, wrong
 * item, rate difference); a search of 2+ letters matches the return number or the supplier name; the date range
 * filters the return date, inclusive.
 */
@Service
public class PurchaseReturnService {

    static final int MIN_SEARCH = 2;
    /** The platform list of why goods go back. */
    static final String REASONS = "purchase_return_reason";

    private final PurchaseReturnRepository returns;
    private final LookupLists lookups;
    private final ReturnLabelRepository names;
    private final PurchaseReturnMapper mapper;
    private final ReturnBranches branches;
    private final PurchaseReturnProperties properties;

    PurchaseReturnService(PurchaseReturnRepository returns, LookupLists lookups, ReturnLabelRepository names,
            PurchaseReturnMapper mapper,
            ReturnBranches branches,
            PurchaseReturnProperties properties) {
        this.returns = returns;
        this.lookups = lookups;
        this.names = names;
        this.mapper = mapper;
        this.branches = branches;
        this.properties = properties;
    }

    /** The list filters as the API receives them (all optional). */
    public record Filters(String status, UUID supplierId, UUID branchId, String reason, String q, LocalDate from,
            LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public PurchaseReturnPageResponse list(Filters f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? null : SearchText.tidy(f.q());
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        PurchaseReturnStatus status = null;
        if (f.status() != null && !f.status().isBlank()) {
            status = PurchaseReturnStatus.parse(f.status()).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                    "RETURNS_STATUS_INVALID", "Choose a status from the list."));
        }
        String reason = null;
        if (f.reason() != null && !f.reason().isBlank()) {
            reason = f.reason().trim();
            if (!lookups.contains(REASONS, reason)) {
                throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_REASON_INVALID",
                        "Choose a reason from the list.");
            }
        }
        Page<PurchaseReturn> found = returns.findAll(PurchaseReturnSpecifications.returns(tenantId,
                new PurchaseReturnSpecifications.Filter(status, f.supplierId(), f.branchId(), reason, search, f.from(),
                        f.to())), Paging.at(page, size));
        Map<UUID, Long> lines = found.isEmpty() ? Map.of()
                : returns.lineCounts(tenantId, found.map(PurchaseReturn::getId).getContent()).stream().collect(Collectors
                        .toMap(PurchaseReturnRepository.LineCount::getId, PurchaseReturnRepository.LineCount::getLineCount));
        Map<String, String> labels = labels();
        List<PurchaseReturnSummaryResponse> rows = found.map(r -> mapper.toSummary(r,
                labels.getOrDefault(r.getReason(), r.getReason()), lines.getOrDefault(r.getId(), 0L).intValue()))
                .getContent();
        return new PurchaseReturnPageResponse(rows, page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public PurchaseReturnDetailResponse get(UUID id) {
        return detail(returns.findWithLines(TenantContext.requireTenantId(), id)
                .orElseThrow(PurchaseReturnService::notFound));
    }

    /** What the screen shows of a return whose lines are read. */
    PurchaseReturnDetailResponse detail(PurchaseReturn r) {
        return mapper.toDetail(r, labels().getOrDefault(r.getReason(), r.getReason()));
    }

    private Map<String, String> labels() {
        return names.of(REASONS);
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_PURCHASE_RETURN_NOT_FOUND", "This return isn't there.");
    }

    @Transactional(readOnly = true)
    public PurchaseReturnOptionsResponse options() {
        return new PurchaseReturnOptionsResponse(lookups.options(REASONS).stream().map(mapper::toReason).toList(),
                Arrays.stream(PurchaseReturnStatus.values()).map(Enum::name).toList(),
                branches.usable(TenantContext.requireTenantId()).stream().map(mapper::toBranch).toList(),
                properties.maxLines(), PurchaseReturnRules.NOTES_MAX, PurchaseReturnRules.CANCEL_REASON_MAX);
    }

}

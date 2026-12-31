package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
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
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.identity.api.UserBranches;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.returns.domain.Claim;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnItem;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaim;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimStatus;
import com.setupsworks.marunthagam.modules.returns.dto.request.SupplierClaimCreateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SupplierClaimLineRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimCreatedResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimPageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SupplierClaimSummaryResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.SupplierClaimMapper;
import com.setupsworks.marunthagam.modules.returns.repository.ClaimSpecifications;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnItemRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnLabelRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPartyRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SupplierClaimRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Supplier claims (RET-04): an expiry or breakage claim raised on a supplier for a list of batches and tracked until the
 * supplier's credit note arrives. Reading needs {@code returns.claim.view}; every change needs
 * {@code returns.claim.manage}. Tenant from the token only.
 *
 * <p><b>A claim is a record.</b> It takes no stock out and posts no voucher: the Purchase return page (stock OUT, debit
 * note) and the supplier ledger are not built. Settling a claim stores the credit note the supplier sent.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; the list is also in the module AGENTS.md):
 * <ul>
 * <li>OPEN -> SUBMITTED ("sent to the supplier") -> SETTLED (credit note number, date and amount) or REJECTED (reason);
 * OPEN -> CANCELLED (reason). The last three are final. Nothing is deleted; only an OPEN claim can be changed.</li>
 * <li>The claim date is today (injected Clock). The supplier must be active; a medicine must be active (a discontinued
 * medicine can be claimed: that is exactly when stock is stuck). At most {@code meno.returns.claim.max-lines} lines (200).</li>
 * <li>Per line: batch number (1 to 30 characters), expiry date (any date: an expiry claim is usually past it), a
 * quantity above 0 and the rate claimed per unit above 0. The line amount is quantity times rate, the claim total their
 * sum, 4 decimals. A medicine + batch + expiry appears once per claim. The type (Expiry / Breakage) is a platform list.</li>
 * <li>The credit the supplier gives may differ from the total claimed (part credits are normal). The credit note date is
 * not after today and not before the claim date.</li>
 * <li>The claim belongs to a branch the person works at (the owner works at all). The number is the
 * "SUPPLIER_CLAIM" series of that branch and financial year, taken in the same transaction.</li>
 * <li>Idempotency-Key: the same key again returns the claim the first call made (200), as long as it is for the same
 * supplier and number of lines; otherwise COMMON_IDEMPOTENCY_MISMATCH (422).</li>
 * </ul>
 */
@Service
public class SupplierClaimService {

    /** The number series document type (a platform list row added by V202612081000). */
    static final String DOC_TYPE = "SUPPLIER_CLAIM";
    /** The platform list of what a claim can be for. */
    static final String TYPES = "supplier_claim_type";
    static final int MIN_SEARCH = 2;

    private final SupplierClaimRepository claims;
    private final ReturnItemRepository items;
    private final ReturnPartyRepository parties;
    private final ReturnPlaceRepository places;
    private final LookupLists lookups;
    private final ReturnLabelRepository names;
    private final SupplierClaimMapper mapper;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final UserBranches userBranches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final AuditRecorder audit;
    private final SupplierClaimProperties properties;
    private final Clock clock;

    SupplierClaimService(SupplierClaimRepository claims, ReturnItemRepository items, ReturnPartyRepository parties,
            ReturnPlaceRepository places, LookupLists lookups, ReturnLabelRepository names,
            SupplierClaimMapper mapper,
            SupplierLookup suppliers, CatalogFacade catalog, BranchDirectory branches,
            UserBranches userBranches, BranchFiscalYear years, NumberSeriesFacade numbers,
            AuditRecorder audit, SupplierClaimProperties properties, Clock clock) {
        this.claims = claims;
        this.items = items;
        this.parties = parties;
        this.places = places;
        this.lookups = lookups;
        this.names = names;
        this.mapper = mapper;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.branches = branches;
        this.userBranches = userBranches;
        this.years = years;
        this.numbers = numbers;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    public record Filters(String status, UUID supplierId, UUID branchId, String claimType, String q, LocalDate from,
            LocalDate to) {
    }

    /** A line whose values are parsed and checked. */
    private record CheckedLine(UUID itemId, String batchNo, LocalDate expiryDate, BigDecimal qty, BigDecimal rate,
            BigDecimal amount, String notes) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public SupplierClaimPageResponse list(Filters f, int page, int size) {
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
        SupplierClaimStatus status = f.status() == null || f.status().isBlank() ? null : status(f.status());
        String type = f.claimType() == null || f.claimType().isBlank() ? null : claimType(f.claimType());
        ClaimSpecifications.Filter filter = new ClaimSpecifications.Filter(status, f.supplierId(), f.branchId(), type, search, f.from(), f.to());
        Page<SupplierClaim> found = claims.findAll(ClaimSpecifications.supplier(tenantId, filter), Paging.at(page, size));
        Map<UUID, Long> lines = found.isEmpty() ? Map.of()
                : claims.lineCounts(tenantId, found.map(SupplierClaim::getId).getContent()).stream().collect(Collectors
                        .toMap(SupplierClaimRepository.LineCount::getId, SupplierClaimRepository.LineCount::getLineCount));
        Map<String, String> labels = labels();
        List<SupplierClaimSummaryResponse> rows = found.map(c -> mapper.toSummary(c, labels.getOrDefault(c.getClaimType(), c.getClaimType()),
                lines.getOrDefault(c.getId(), 0L).intValue())).getContent();
        return new SupplierClaimPageResponse(rows, page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public SupplierClaimDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(claims.findWithLines(tenantId, id).orElseThrow(SupplierClaimService::notFound));
    }

    @Transactional(readOnly = true)
    public SupplierClaimOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        return new SupplierClaimOptionsResponse(
                usableBranches(tenantId).stream().map(mapper::toBranch).toList(),
                lookups.options(TYPES).stream().map(mapper::toType).toList(),
                properties.maxLines(), SupplierClaimRules.NOTES_MAX, SupplierClaimRules.LINE_NOTES_MAX,
                SupplierClaimRules.BATCH_NO_MAX, SupplierClaimRules.REASON_MAX, SupplierClaimRules.CREDIT_NOTE_NO_MAX,
                Arrays.stream(SupplierClaimStatus.values()).map(Enum::name).toList());
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public SupplierClaimCreatedResponse create(SupplierClaimCreateRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            claims.lock("supplier-claim:" + tenantId + ":" + idempotencyKey);
            SupplierClaim earlier = claims.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, cmd);
            }
        }
        LocalDate docDate = LocalDate.now(clock);
        String type = claimType(cmd.claimType());
        List<CheckedLine> lines = checkLines(cmd.lines());
        String notes = notes(cmd.notes());
        SupplierRef supplier = activeSupplier(tenantId, cmd.supplierId());
        checkItems(cmd.lines());
        UUID branchId = branch(tenantId, cmd.branchId());
        UUID fyId = years.on(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                ErrorKind.RULE_VIOLATION, "RETURNS_CLAIM_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        SupplierClaim claim = new SupplierClaim(tenantId,
                new Claim.Number(places.getReferenceById(branchId), fyId, docNo, docDate),
                content(tenantId, supplier.id(), type, notes, lines), idempotencyKey, userId, clock.instant());
        claims.saveAndFlush(claim);
        SupplierClaimDetailResponse created = detail(claim);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUPPLIER_CLAIM, claim.getId(),
                "Supplier claim " + docNo + " on " + supplier.name()).after(snapshot(created)));
        return new SupplierClaimCreatedResponse(created, false);
    }

    /**
     * Changes an OPEN claim: the supplier, the type, the notes and the lines, which are replaced. The number, the claim date
     * and the branch stay, and the person must work at that branch. The same checks as raising it.
     */
    @Transactional
    public SupplierClaimDetailResponse update(UUID id, SupplierClaimCreateRequest cmd, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierClaim claim = claims.findForUpdate(tenantId, id).orElseThrow(SupplierClaimService::notFound);
        checkVersion(claim, version);
        if (!claim.getStatus().canSubmit()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_CLAIM_NOT_EDITABLE",
                    "Only a claim that has not been sent to the supplier can be changed.");
        }
        branch(tenantId, claim.getPlace().getId());
        claims.findWithLines(tenantId, id); // reads the lines and names into the locked claim
        SupplierClaimDetailResponse before = detail(claim);
        String type = claimType(cmd.claimType());
        List<CheckedLine> lines = checkLines(cmd.lines());
        String notes = notes(cmd.notes());
        if (!claim.getParty().getId().equals(cmd.supplierId())) {
            activeSupplier(tenantId, cmd.supplierId());
        }
        checkItems(cmd.lines());
        claim.removeLines();
        claims.flush();
        claim.change(content(tenantId, cmd.supplierId(), type, notes, lines), TenantContext.userId().orElse(null),
                clock.instant());
        SupplierClaimDetailResponse after = saved(tenantId, claim);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER_CLAIM, id,
                "Changed supplier claim " + claim.getDocNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** OPEN to SUBMITTED: the claim went to the supplier. {@code version} is the one the screen read. */
    @Transactional
    public SupplierClaimDetailResponse submit(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierClaim claim = claims.findForUpdate(tenantId, id).orElseThrow(SupplierClaimService::notFound);
        checkVersion(claim, version);
        if (!claim.getStatus().canSubmit()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_CLAIM_NOT_SUBMITTABLE",
                    "Only a claim that is still open can be marked as sent to the supplier.");
        }
        Map<String, Object> was = statusSnapshot(claim.getStatus().name());
        claim.submit(TenantContext.userId().orElse(null), clock.instant());
        SupplierClaimDetailResponse after = saved(tenantId, claim);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER_CLAIM, id,
                "Sent supplier claim " + claim.getDocNo() + " to the supplier")
                .before(was).after(statusSnapshot(after.status())));
        return after;
    }

    /** SUBMITTED to SETTLED: the supplier's credit note arrived. */
    @Transactional
    public SupplierClaimDetailResponse settle(UUID id, String creditNoteNo, LocalDate creditNoteDate, String creditAmount,
            long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierClaim claim = claims.findForUpdate(tenantId, id).orElseThrow(SupplierClaimService::notFound);
        checkVersion(claim, version);
        if (!claim.getStatus().canAnswer()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_CLAIM_NOT_ANSWERABLE",
                    "A credit note can only be recorded for a claim that was sent to the supplier and is still waiting.");
        }
        String no = SupplierClaimRules.clean(creditNoteNo);
        if (no == null || no.length() > SupplierClaimRules.CREDIT_NOTE_NO_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_CREDIT_NO_INVALID",
                    "Enter the credit note number, up to " + SupplierClaimRules.CREDIT_NOTE_NO_MAX + " characters.")
                    .setProperty("field", "creditNoteNo");
        }
        SupplierClaimRules.checkCreditNoteDate(creditNoteDate, claim.getDocDate(), LocalDate.now(clock));
        BigDecimal amount = SupplierClaimRules.creditAmount(creditAmount);
        Map<String, Object> was = statusSnapshot(claim.getStatus().name());
        claim.settle(new Claim.CreditNote(no, creditNoteDate, amount), TenantContext.userId().orElse(null),
                clock.instant());
        SupplierClaimDetailResponse after = saved(tenantId, claim);
        Map<String, Object> now = statusSnapshot(after.status());
        now.put("creditNoteNo", no);
        now.put("creditNoteDate", creditNoteDate.toString());
        now.put("creditAmount", after.creditAmount());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER_CLAIM, id,
                "Recorded the credit note " + no + " for supplier claim " + claim.getDocNo()).before(was).after(now));
        return after;
    }

    /** SUBMITTED to REJECTED: the supplier refused the claim; the reason is kept. */
    @Transactional
    public SupplierClaimDetailResponse reject(UUID id, String reasonText, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierClaim claim = claims.findForUpdate(tenantId, id).orElseThrow(SupplierClaimService::notFound);
        checkVersion(claim, version);
        if (!claim.getStatus().canAnswer()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_CLAIM_NOT_ANSWERABLE",
                    "Only a claim that was sent to the supplier and is still waiting can be marked as refused.");
        }
        return close(tenantId, claim, SupplierClaimStatus.REJECTED, reason(reasonText), "Marked supplier claim "
                + claim.getDocNo() + " as refused by the supplier");
    }

    /** OPEN to CANCELLED, with a reason; the claim stays on record. */
    @Transactional
    public SupplierClaimDetailResponse cancel(UUID id, String reasonText, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierClaim claim = claims.findForUpdate(tenantId, id).orElseThrow(SupplierClaimService::notFound);
        checkVersion(claim, version);
        if (!claim.getStatus().canCancel()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_CLAIM_NOT_CANCELLABLE",
                    "Only a claim that has not been sent to the supplier can be cancelled.");
        }
        return close(tenantId, claim, SupplierClaimStatus.CANCELLED, reason(reasonText),
                "Cancelled supplier claim " + claim.getDocNo());
    }

    // ------------------------------------------------------------------ helpers

    private SupplierClaimDetailResponse close(UUID tenantId, SupplierClaim claim, SupplierClaimStatus to, String reason,
            String summary) {
        Map<String, Object> was = statusSnapshot(claim.getStatus().name());
        claim.close(to, reason, TenantContext.userId().orElse(null), clock.instant());
        SupplierClaimDetailResponse after = saved(tenantId, claim);
        Map<String, Object> now = statusSnapshot(after.status());
        now.put("closeReason", reason);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER_CLAIM, claim.getId(), summary)
                .before(was).after(now));
        return after;
    }

    private static String reason(String text) {
        String reason = SupplierClaimRules.clean(text);
        if (reason == null || reason.length() > SupplierClaimRules.REASON_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_REASON_INVALID",
                    "Say why, in up to " + SupplierClaimRules.REASON_MAX + " characters.").setProperty("field", "reason");
        }
        return reason;
    }

    private SupplierClaimCreatedResponse replay(SupplierClaim earlier, SupplierClaimCreateRequest cmd) {
        if (!earlier.getParty().getId().equals(cmd.supplierId()) || earlier.getLines().size() != cmd.lines().size()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different supplier claim.");
        }
        return new SupplierClaimCreatedResponse(detail(earlier), true);
    }

    /** The type must be one of the platform list; returns it as stored (upper case). */
    private String claimType(String text) {
        String wanted = text == null ? "" : text.trim();
        return lookups.options(TYPES).stream().map(LookupLists.LookupItem::code)
                .filter(c -> c.equalsIgnoreCase(wanted)).findFirst().orElseThrow(() -> new MarunthagamException(
                        ErrorKind.INVALID, "RETURNS_CLAIM_TYPE_INVALID", "Choose what the claim is for: "
                        + lookups.options(TYPES).stream().map(LookupLists.LookupItem::label)
                                .collect(Collectors.joining(" or ")) + ".").setProperty("field", "claimType"));
    }

    /** Count, quantity, rate and duplicate checks (no database needed); returns the lines parsed with their amounts. */
    private List<CheckedLine> checkLines(List<SupplierClaimLineRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_LINES_REQUIRED",
                    "Add at least one batch to the claim.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_TOO_MANY_LINES",
                    "A claim can have at most " + properties.maxLines() + " lines. Split it into two claims.")
                    .setProperty("field", "lines");
        }
        Set<String> seen = new HashSet<>();
        List<CheckedLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            SupplierClaimLineRequest l = lines.get(i);
            String path = "lines[" + i + "]";
            if (l.itemId() == null) {
                throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_ITEM_REQUIRED",
                        "Choose the medicine.").setProperty("field", path + ".itemId");
            }
            String batchNo = SupplierClaimRules.batchNo(l.batchNo(), path + ".batchNo");
            if (l.expiryDate() == null) {
                throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_EXPIRY_REQUIRED",
                        "Enter the expiry date.").setProperty("field", path + ".expiryDate");
            }
            BigDecimal qty = SupplierClaimRules.qty(l.qty(), path + ".qty");
            BigDecimal rate = SupplierClaimRules.rate(l.rate(), path + ".rate");
            String lineNotes = SupplierClaimRules.clean(l.notes());
            if (lineNotes != null && lineNotes.length() > SupplierClaimRules.LINE_NOTES_MAX) {
                throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_NOTES_INVALID",
                        "Notes can be up to " + SupplierClaimRules.LINE_NOTES_MAX + " characters.")
                        .setProperty("field", path + ".notes");
            }
            if (!seen.add(SupplierClaimRules.lineKey(l.itemId(), batchNo, l.expiryDate()))) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_CLAIM_DUPLICATE_BATCH",
                        "This medicine with the same batch and expiry is already on the claim. Add its quantity to "
                                + "that line instead.").setProperty("field", path + ".batchNo");
            }
            out.add(new CheckedLine(l.itemId(), batchNo, l.expiryDate(), qty, rate,
                    SupplierClaimRules.amount(qty, rate), lineNotes));
        }
        return out;
    }

    private static String notes(String text) {
        String t = SupplierClaimRules.clean(text);
        if (t != null && t.length() > SupplierClaimRules.NOTES_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_NOTES_INVALID",
                    "Notes can be up to " + SupplierClaimRules.NOTES_MAX + " characters.").setProperty("field", "notes");
        }
        return t;
    }

    private void checkItems(List<SupplierClaimLineRequest> lines) {
        for (int i = 0; i < lines.size(); i++) {
            String field = "lines[" + i + "].itemId";
            ItemRef item = catalog.findItem(lines.get(i).itemId()).orElseThrow(() -> new MarunthagamException(
                    ErrorKind.NOT_FOUND, "RETURNS_CLAIM_ITEM_NOT_FOUND", "This medicine doesn't exist.")
                    .setProperty("field", field));
            if (!item.active()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_CLAIM_ITEM_INACTIVE",
                        item.name() + " is not active, so it can't be claimed.").setProperty("field", field);
            }
        }
    }

    private SupplierRef activeSupplier(UUID tenantId, UUID supplierId) {
        SupplierRef s = suppliers.find(tenantId, supplierId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!s.active()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_CLAIM_SUPPLIER_INACTIVE",
                    s.name() + " is not active, so you can't raise a claim on them.");
        }
        return s;
    }

    private List<BranchSummary> usableBranches(UUID tenantId) {
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = userBranches.usable(tenantId, TenantContext.userId().orElse(null),
                all.stream().map(BranchSummary::id).toList());
        return all.stream().filter(b -> usable.contains(b.id())).toList();
    }

    /** The branch asked for when the person works there, else their only branch. */
    private UUID branch(UUID tenantId, UUID wanted) {
        List<BranchSummary> usable = usableBranches(tenantId);
        if (wanted != null) {
            return usable.stream().map(BranchSummary::id).filter(wanted::equals).findFirst().orElseThrow(
                    () -> new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_CLAIM_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_BRANCH_REQUIRED",
                "Choose the branch the claim is raised from.").setProperty("field", "branchId");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_CLAIM_NOT_FOUND",
                "This supplier claim doesn't exist.");
    }

    private static void checkVersion(SupplierClaim claim, long version) {
        if (version != claim.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static SupplierClaimStatus status(String text) {
        return SupplierClaimStatus.parse(text).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                "RETURNS_STATUS_INVALID", "Status must be one of " + Arrays.stream(SupplierClaimStatus.values())
                        .map(Enum::name).collect(Collectors.joining(", ")) + ".").setProperty("field", "status"));
    }

    /** The claim's content for saving, with the medicines read in one go. */
    private Claim.Content content(UUID tenantId, UUID supplierId, String type, String notes, List<CheckedLine> lines) {
        Map<UUID, ReturnItem> byId = items.findByTenantIdAndIdIn(tenantId,
                lines.stream().map(CheckedLine::itemId).distinct().toList()).stream()
                .collect(Collectors.toMap(ReturnItem::getId, Function.identity()));
        return new Claim.Content(parties.getReferenceById(supplierId), type, notes, lines.stream()
                .map(l -> new Claim.LineContent(byId.get(l.itemId()), l.batchNo(), l.expiryDate(), l.qty(), l.rate(),
                        l.amount(), l.notes())).toList());
    }

    /** Saves the locked claim, which raises its version, and reads what its screen shows. */
    private SupplierClaimDetailResponse saved(UUID tenantId, SupplierClaim claim) {
        claims.flush(); // not save(): the claim is already managed, and merging it would copy its new lines
        return detail(claims.findWithLines(tenantId, claim.getId()).orElse(claim));
    }

    private SupplierClaimDetailResponse detail(SupplierClaim claim) {
        return mapper.toDetail(claim, labels().getOrDefault(claim.getClaimType(), claim.getClaimType()));
    }

    private Map<String, String> labels() {
        return names.of(TYPES);
    }

    private static Map<String, Object> snapshot(SupplierClaimDetailResponse c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", c.docNo());
        m.put("status", c.status());
        m.put("claimType", c.claimType());
        m.put("branchId", c.branchId().toString());
        m.put("supplierId", c.supplier().id().toString());
        m.put("docDate", c.docDate().toString());
        m.put("claimedTotal", c.claimedTotal());
        List<Map<String, String>> lines = new ArrayList<>();
        for (SupplierClaimLineResponse l : c.lines()) {
            Map<String, String> line = new LinkedHashMap<>();
            line.put("itemId", l.itemId().toString());
            line.put("batchNo", l.batchNo());
            line.put("expiryDate", l.expiryDate().toString());
            line.put("qty", l.qty());
            line.put("rate", l.rate());
            line.put("amount", l.amount());
            lines.add(line);
        }
        m.put("lines", lines);
        return m;
    }

    private static Map<String, Object> statusSnapshot(String status) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", status);
        return m;
    }
}

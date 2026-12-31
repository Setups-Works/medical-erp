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
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.returns.domain.Claim;
import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaim;
import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaimRules;
import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaimStatus;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnItem;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;
import com.setupsworks.marunthagam.modules.returns.dto.request.CustomerClaimCreateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.CustomerClaimLineRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimCreatedResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimPageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CustomerClaimSummaryResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.CustomerClaimMapper;
import com.setupsworks.marunthagam.modules.returns.repository.ClaimSpecifications;
import com.setupsworks.marunthagam.modules.returns.repository.CustomerClaimRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnItemRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnLabelRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPartyRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer (retailer) claims (WHS-13): a claim a customer makes on us for short supply, damaged goods or a rate
 * difference, tracked until it is resolved by a credit note. Reading needs {@code returns.customerclaim.view}; every
 * change needs {@code returns.customerclaim.manage} (checked on the controller). Tenant from the token only.
 *
 * <p><b>A claim is a record.</b> It moves no stock and posts no voucher or credit note: the sales credit note flow is
 * not built (R-08). Resolving a claim stores the number, date and amount of the credit note that was given.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; the list is also in the module AGENTS.md):
 * <ul>
 * <li>OPEN -> RESOLVED (credit note number, date and amount) or REJECTED (reason); OPEN -> CANCELLED (reason). The last
 * three are final. Nothing is deleted; editing a claim is not built.</li>
 * <li>The claim date is today (injected Clock). The customer must be active and not merged away; a medicine must be
 * active. At most {@code meno.returns.customer-claim.max-lines} lines (200).</li>
 * <li>Per line: a quantity above 0, the amount per unit to credit above 0 (for a rate difference, the difference per
 * unit), an optional batch number (1 to 30 characters). The line amount is quantity times rate and the claim total
 * their sum, 4 decimals. A medicine + batch appears once per claim. The type (short supply, damage, rate difference)
 * is a platform list. An optional reference to the customer's bill (40 characters).</li>
 * <li>The credit given may differ from the total claimed. The credit note date is not after today and not before the
 * claim date.</li>
 * <li>The claim belongs to a branch the person works at. The number is the "CUSTOMER_CLAIM" series of that branch and
 * financial year, taken in the same transaction.</li>
 * <li>Idempotency-Key: the same key again returns the claim the first call made (200), as long as it is for the same
 * customer and number of lines; otherwise COMMON_IDEMPOTENCY_MISMATCH (422).</li>
 * </ul>
 */
@Service
public class CustomerClaimService {

    /** The number series document type (a platform list row added by V202612191400). */
    static final String DOC_TYPE = "CUSTOMER_CLAIM";
    /** The platform list of what a claim can be for. */
    static final String TYPES = "customer_claim_type";
    static final int MIN_SEARCH = 2;

    private final CustomerClaimRepository claims;
    private final ReturnItemRepository items;
    private final ReturnPartyRepository parties;
    private final ReturnPlaceRepository places;
    private final LookupLists lookups;
    private final ReturnLabelRepository names;
    private final CustomerClaimMapper mapper;
    private final CustomerLookup customers;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final UserBranches userBranches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final SettingsFacade settings;
    private final AuditRecorder audit;
    private final CustomerClaimProperties properties;
    private final Clock clock;

    CustomerClaimService(CustomerClaimRepository claims, ReturnItemRepository items, ReturnPartyRepository parties,
            ReturnPlaceRepository places, LookupLists lookups, ReturnLabelRepository names,
            CustomerClaimMapper mapper,
            CustomerLookup customers, CatalogFacade catalog, BranchDirectory branches,
            UserBranches userBranches, BranchFiscalYear years, NumberSeriesFacade numbers,
            SettingsFacade settings, AuditRecorder audit, CustomerClaimProperties properties, Clock clock) {
        this.claims = claims;
        this.items = items;
        this.parties = parties;
        this.places = places;
        this.lookups = lookups;
        this.names = names;
        this.mapper = mapper;
        this.customers = customers;
        this.catalog = catalog;
        this.branches = branches;
        this.userBranches = userBranches;
        this.years = years;
        this.numbers = numbers;
        this.settings = settings;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    public record Filters(String status, UUID customerId, UUID branchId, String claimType, String q, LocalDate from,
            LocalDate to) {
    }

    /** A line whose values are parsed and checked. */
    private record CheckedLine(UUID itemId, String batchNo, LocalDate expiryDate, BigDecimal qty, BigDecimal rate,
            BigDecimal amount, String notes) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public CustomerClaimPageResponse list(Filters f, int page, int size) {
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
        CustomerClaimStatus status = f.status() == null || f.status().isBlank() ? null : status(f.status());
        String type = f.claimType() == null || f.claimType().isBlank() ? null : claimType(f.claimType());
        ClaimSpecifications.Filter filter = new ClaimSpecifications.Filter(status, f.customerId(), f.branchId(), type, search, f.from(), f.to());
        Page<CustomerClaim> found = claims.findAll(ClaimSpecifications.customer(tenantId, filter), Paging.at(page, size));
        Map<UUID, Long> lines = found.isEmpty() ? Map.of()
                : claims.lineCounts(tenantId, found.map(CustomerClaim::getId).getContent()).stream().collect(Collectors
                        .toMap(CustomerClaimRepository.LineCount::getId, CustomerClaimRepository.LineCount::getLineCount));
        Map<String, String> labels = labels();
        List<CustomerClaimSummaryResponse> rows = found.map(c -> mapper.toSummary(c, labels.getOrDefault(c.getClaimType(), c.getClaimType()),
                lines.getOrDefault(c.getId(), 0L).intValue())).getContent();
        return new CustomerClaimPageResponse(rows, page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public CustomerClaimDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(claims.findWithLines(tenantId, id).orElseThrow(CustomerClaimService::notFound));
    }

    @Transactional(readOnly = true)
    public CustomerClaimOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        return new CustomerClaimOptionsResponse(
                usableBranches(tenantId).stream().map(mapper::toBranch).toList(),
                lookups.options(TYPES).stream().map(mapper::toType).toList(),
                properties.maxLines(), SupplierClaimRules.NOTES_MAX, SupplierClaimRules.LINE_NOTES_MAX,
                CustomerClaimRules.BATCH_NO_MAX, CustomerClaimRules.INVOICE_REF_MAX, SupplierClaimRules.REASON_MAX,
                SupplierClaimRules.CREDIT_NOTE_NO_MAX,
                Arrays.stream(CustomerClaimStatus.values()).map(Enum::name).toList(), mapper.toPolicy(policy()));
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public CustomerClaimCreatedResponse create(CustomerClaimCreateRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            claims.lock("customer-claim:" + tenantId + ":" + idempotencyKey);
            CustomerClaim earlier = claims.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, cmd);
            }
        }
        LocalDate docDate = LocalDate.now(clock);
        String type = claimType(cmd.claimType());
        List<CheckedLine> lines = checkLines(cmd.lines());
        checkPolicy(type, cmd.invoiceDate(), lines, docDate);
        String invoiceRef = CustomerClaimRules.invoiceRef(cmd.invoiceRef());
        String notes = notes(cmd.notes());
        CustomerRef customer = activeCustomer(tenantId, cmd.customerId());
        checkItems(cmd.lines());
        UUID branchId = branch(tenantId, cmd.branchId());
        UUID fyId = years.on(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                ErrorKind.RULE_VIOLATION, "RETURNS_CLAIM_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        CustomerClaim claim = new CustomerClaim(tenantId,
                new Claim.Number(places.getReferenceById(branchId), fyId, docNo, docDate),
                content(tenantId, customer.id(), type, notes, lines),
                new CustomerClaim.Bill(invoiceRef, cmd.invoiceDate()), idempotencyKey, userId, clock.instant());
        claims.saveAndFlush(claim);
        CustomerClaimDetailResponse created = detail(claim);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_CLAIM, claim.getId(),
                "Customer claim " + docNo + " from " + customer.name()).after(snapshot(created)));
        return new CustomerClaimCreatedResponse(created, false);
    }

    /**
     * Changes an OPEN claim: the customer, the type, the notes and the lines, which are replaced. The number, the claim date
     * and the branch stay, and the person must work at that branch. The same checks as raising it.
     */
    @Transactional
    public CustomerClaimDetailResponse update(UUID id, CustomerClaimCreateRequest cmd, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        CustomerClaim claim = claims.findForUpdate(tenantId, id).orElseThrow(CustomerClaimService::notFound);
        checkVersion(claim, version);
        if (!claim.getStatus().canAnswer()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_CUSTOMER_CLAIM_NOT_OPEN",
                    "This claim is already closed, so it can't be changed.");
        }
        branch(tenantId, claim.getPlace().getId());
        claims.findWithLines(tenantId, id); // reads the lines and names into the locked claim
        CustomerClaimDetailResponse before = detail(claim);
        String type = claimType(cmd.claimType());
        List<CheckedLine> lines = checkLines(cmd.lines());
        checkPolicy(type, cmd.invoiceDate(), lines, claim.getDocDate());
        String invoiceRef = CustomerClaimRules.invoiceRef(cmd.invoiceRef());
        String notes = notes(cmd.notes());
        if (!claim.getParty().getId().equals(cmd.customerId())) {
            activeCustomer(tenantId, cmd.customerId());
        }
        checkItems(cmd.lines());
        claim.removeLines();
        claims.flush();
        claim.change(content(tenantId, cmd.customerId(), type, notes, lines),
                new CustomerClaim.Bill(invoiceRef, cmd.invoiceDate()), TenantContext.userId().orElse(null),
                clock.instant());
        CustomerClaimDetailResponse after = saved(tenantId, claim);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_CLAIM, id,
                "Changed customer claim " + claim.getDocNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** OPEN to RESOLVED: the credit note that settled the claim. {@code version} is the one the screen read. */
    @Transactional
    public CustomerClaimDetailResponse resolve(UUID id, String creditNoteNo, LocalDate creditNoteDate, String creditAmount,
            long version) {
        UUID tenantId = TenantContext.requireTenantId();
        CustomerClaim claim = claims.findForUpdate(tenantId, id).orElseThrow(CustomerClaimService::notFound);
        checkVersion(claim, version);
        if (!claim.getStatus().canAnswer()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_CUSTOMER_CLAIM_NOT_OPEN",
                    "This claim is already closed, so it can't be changed.");
        }
        String no = SupplierClaimRules.clean(creditNoteNo);
        if (no == null || no.length() > SupplierClaimRules.CREDIT_NOTE_NO_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_CREDIT_NO_INVALID",
                    "Enter the credit note number, up to " + SupplierClaimRules.CREDIT_NOTE_NO_MAX + " characters.")
                    .setProperty("field", "creditNoteNo");
        }
        CustomerClaimRules.checkCreditNoteDate(creditNoteDate, claim.getDocDate(), LocalDate.now(clock));
        BigDecimal amount = SupplierClaimRules.creditAmount(creditAmount);
        Map<String, Object> was = statusSnapshot(claim.getStatus().name());
        claim.resolve(new Claim.CreditNote(no, creditNoteDate, amount), TenantContext.userId().orElse(null),
                clock.instant());
        CustomerClaimDetailResponse after = saved(tenantId, claim);
        Map<String, Object> now = statusSnapshot(after.status());
        now.put("creditNoteNo", no);
        now.put("creditNoteDate", creditNoteDate.toString());
        now.put("creditAmount", after.creditAmount());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_CLAIM, id,
                "Resolved customer claim " + claim.getDocNo() + " with credit note " + no)
                .before(was).after(now));
        return after;
    }

    /** OPEN to REJECTED: we refused the claim; the reason is kept. */
    @Transactional
    public CustomerClaimDetailResponse reject(UUID id, String reasonText, long version) {
        return close(id, CustomerClaimStatus.REJECTED, reasonText, version, "Refused customer claim ");
    }

    /** OPEN to CANCELLED, with a reason; the claim stays on record. */
    @Transactional
    public CustomerClaimDetailResponse cancel(UUID id, String reasonText, long version) {
        return close(id, CustomerClaimStatus.CANCELLED, reasonText, version, "Cancelled customer claim ");
    }

    // ------------------------------------------------------------------ helpers

    private CustomerClaimDetailResponse close(UUID id, CustomerClaimStatus to, String reasonText, long version,
            String summary) {
        UUID tenantId = TenantContext.requireTenantId();
        CustomerClaim claim = claims.findForUpdate(tenantId, id).orElseThrow(CustomerClaimService::notFound);
        checkVersion(claim, version);
        if (!claim.getStatus().canAnswer()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_CUSTOMER_CLAIM_NOT_OPEN",
                    "This claim is already closed, so it can't be changed.");
        }
        String reason = reason(reasonText);
        Map<String, Object> was = statusSnapshot(claim.getStatus().name());
        claim.close(to, reason, TenantContext.userId().orElse(null), clock.instant());
        CustomerClaimDetailResponse after = saved(tenantId, claim);
        Map<String, Object> now = statusSnapshot(after.status());
        now.put("closeReason", reason);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_CLAIM, id, summary + claim.getDocNo())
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

    private CustomerClaimCreatedResponse replay(CustomerClaim earlier, CustomerClaimCreateRequest cmd) {
        if (!earlier.getParty().getId().equals(cmd.customerId()) || earlier.getLines().size() != cmd.lines().size()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different customer claim.");
        }
        return new CustomerClaimCreatedResponse(detail(earlier), true);
    }

    /** The type must be one of the platform list; returns it as stored (upper case). */
    private String claimType(String text) {
        String wanted = text == null ? "" : text.trim();
        return lookups.options(TYPES).stream().map(LookupLists.LookupItem::code)
                .filter(c -> c.equalsIgnoreCase(wanted)).findFirst().orElseThrow(() -> new MarunthagamException(
                        ErrorKind.INVALID, "RETURNS_CLAIM_TYPE_INVALID", "Choose what the claim is for: "
                        + lookups.options(TYPES).stream().map(LookupLists.LookupItem::label)
                                .collect(Collectors.joining(", ")) + ".").setProperty("field", "claimType"));
    }

    /** Count, quantity, rate and duplicate checks (no database needed); returns the lines parsed with their amounts. */
    private List<CheckedLine> checkLines(List<CustomerClaimLineRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_LINES_REQUIRED",
                    "Add at least one medicine to the claim.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_TOO_MANY_LINES",
                    "A claim can have at most " + properties.maxLines() + " lines. Split it into two claims.")
                    .setProperty("field", "lines");
        }
        Set<String> seen = new HashSet<>();
        List<CheckedLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            CustomerClaimLineRequest l = lines.get(i);
            String path = "lines[" + i + "]";
            if (l.itemId() == null) {
                throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_ITEM_REQUIRED",
                        "Choose the medicine.").setProperty("field", path + ".itemId");
            }
            String batchNo = CustomerClaimRules.optionalBatchNo(l.batchNo(), path + ".batchNo");
            BigDecimal qty = SupplierClaimRules.qty(l.qty(), path + ".qty");
            BigDecimal rate = SupplierClaimRules.rate(l.rate(), path + ".rate");
            String lineNotes = SupplierClaimRules.clean(l.notes());
            if (lineNotes != null && lineNotes.length() > SupplierClaimRules.LINE_NOTES_MAX) {
                throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_NOTES_INVALID",
                        "Notes can be up to " + SupplierClaimRules.LINE_NOTES_MAX + " characters.")
                        .setProperty("field", path + ".notes");
            }
            if (!seen.add(CustomerClaimRules.lineKey(l.itemId(), batchNo))) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_CLAIM_DUPLICATE_BATCH",
                        "This medicine with the same batch is already on the claim. Add its quantity to that line "
                                + "instead.").setProperty("field", path + ".itemId");
            }
            out.add(new CheckedLine(l.itemId(), batchNo, l.expiryDate(), qty, rate,
                    SupplierClaimRules.amount(qty, rate), lineNotes));
        }
        return out;
    }

    /** The tenant's return policy, read from settings (never a constant in code). */
    CustomerClaimRules.Policy policy() {
        return new CustomerClaimRules.Policy(settings.flag("returns.retailer_expiry.enabled"),
                settings.number("returns.retailer_expiry.days_before"),
                settings.number("returns.retailer_expiry.days_after"),
                settings.flag("returns.retailer_breakage.enabled"), settings.number("returns.retailer_breakage.days"));
    }

    private void checkPolicy(String type, LocalDate invoiceDate, List<CheckedLine> lines,
            LocalDate docDate) {
        if (CustomerClaimRules.EXPIRY_RETURN.equals(type)) {
            CustomerClaimRules.Policy policy = policy();
            for (int i = 0; i < lines.size(); i++) {
                CustomerClaimRules.checkExpiryReturn(policy, lines.get(i).expiryDate(), docDate,
                        "lines[" + i + "].expiryDate");
            }
        } else if (CustomerClaimRules.BREAKAGE_RETURN.equals(type)) {
            CustomerClaimRules.checkBreakageReturn(policy(), invoiceDate, docDate);
        } else if (invoiceDate != null && invoiceDate.isAfter(docDate)) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CUSTOMER_CLAIM_INVOICE_DATE_INVALID",
                    "The bill date can't be after today.").setProperty("field", "invoiceDate");
        }
    }

    private static String notes(String text) {
        String t = SupplierClaimRules.clean(text);
        if (t != null && t.length() > SupplierClaimRules.NOTES_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CLAIM_NOTES_INVALID",
                    "Notes can be up to " + SupplierClaimRules.NOTES_MAX + " characters.").setProperty("field", "notes");
        }
        return t;
    }

    private void checkItems(List<CustomerClaimLineRequest> lines) {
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

    private CustomerRef activeCustomer(UUID tenantId, UUID customerId) {
        CustomerRef c = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        if (!c.active() || c.merged()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_CUSTOMER_CLAIM_CUSTOMER_INACTIVE",
                    c.name() + " is not active, so you can't record a claim for them.");
        }
        return c;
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
                "Choose the branch the claim is recorded at.").setProperty("field", "branchId");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_CUSTOMER_CLAIM_NOT_FOUND",
                "This customer claim doesn't exist.");
    }

    private static void checkVersion(CustomerClaim claim, long version) {
        if (version != claim.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static CustomerClaimStatus status(String text) {
        return CustomerClaimStatus.parse(text).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                "RETURNS_STATUS_INVALID", "Status must be one of " + Arrays.stream(CustomerClaimStatus.values())
                        .map(Enum::name).collect(Collectors.joining(", ")) + ".").setProperty("field", "status"));
    }

    /** The claim's content for saving, with the medicines read in one go. */
    private Claim.Content content(UUID tenantId, UUID customerId, String type, String notes, List<CheckedLine> lines) {
        Map<UUID, ReturnItem> byId = items.findByTenantIdAndIdIn(tenantId,
                lines.stream().map(CheckedLine::itemId).distinct().toList()).stream()
                .collect(Collectors.toMap(ReturnItem::getId, Function.identity()));
        return new Claim.Content(parties.getReferenceById(customerId), type, notes, lines.stream()
                .map(l -> new Claim.LineContent(byId.get(l.itemId()), l.batchNo(), l.expiryDate(), l.qty(), l.rate(),
                        l.amount(), l.notes())).toList());
    }

    /** Saves the locked claim, which raises its version, and reads what its screen shows. */
    private CustomerClaimDetailResponse saved(UUID tenantId, CustomerClaim claim) {
        claims.flush(); // not save(): the claim is already managed, and merging it would copy its new lines
        return detail(claims.findWithLines(tenantId, claim.getId()).orElse(claim));
    }

    private CustomerClaimDetailResponse detail(CustomerClaim claim) {
        return mapper.toDetail(claim, labels().getOrDefault(claim.getClaimType(), claim.getClaimType()));
    }

    private Map<String, String> labels() {
        return names.of(TYPES);
    }

    private static Map<String, Object> snapshot(CustomerClaimDetailResponse c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", c.docNo());
        m.put("status", c.status());
        m.put("claimType", c.claimType());
        m.put("branchId", c.branchId().toString());
        m.put("customerId", c.customer().id().toString());
        m.put("docDate", c.docDate().toString());
        m.put("invoiceRef", c.invoiceRef());
        m.put("invoiceDate", c.invoiceDate() == null ? null : c.invoiceDate().toString());
        m.put("claimedTotal", c.claimedTotal());
        List<Map<String, String>> lines = new ArrayList<>();
        for (CustomerClaimLineResponse l : c.lines()) {
            Map<String, String> line = new LinkedHashMap<>();
            line.put("itemId", l.itemId().toString());
            line.put("batchNo", l.batchNo());
            line.put("expiryDate", l.expiryDate() == null ? null : l.expiryDate().toString());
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

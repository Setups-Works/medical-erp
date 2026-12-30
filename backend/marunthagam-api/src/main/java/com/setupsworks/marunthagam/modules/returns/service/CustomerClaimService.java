package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.identity.api.UserBranches;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaimRules;
import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaimStatus;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;
import com.setupsworks.marunthagam.modules.returns.repository.CustomerClaimStore;
import com.setupsworks.marunthagam.modules.returns.repository.CustomerClaimStore.Header;
import com.setupsworks.marunthagam.modules.returns.repository.SupplierClaimStore;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer (retailer) claims (WHS-13): a claim a customer makes on us for short supply, damaged goods or a rate
 * difference, tracked until it is resolved by a credit note. Reading needs {@code returns.customerclaim.view}; every
 * change needs {@code returns.customerclaim.manage}. Tenant from the token only.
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

    public static final String VIEW = "returns.customerclaim.view";
    public static final String MANAGE = "returns.customerclaim.manage";
    /** The number series document type (a platform list row added by V202612191400). */
    static final String DOC_TYPE = "CUSTOMER_CLAIM";
    static final int MIN_SEARCH = 2;

    private final CustomerClaimStore store;
    private final CustomerLookup customers;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final UserBranches userBranches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final CustomerClaimProperties properties;
    private final Clock clock;

    CustomerClaimService(CustomerClaimStore store, CustomerLookup customers, CatalogFacade catalog,
            BranchDirectory branches, UserBranches userBranches, BranchFiscalYear years, NumberSeriesFacade numbers,
            SettingsFacade settings, PermissionChecker permissions, AuditRecorder audit, CustomerClaimProperties properties, Clock clock) {
        this.store = store;
        this.customers = customers;
        this.catalog = catalog;
        this.branches = branches;
        this.userBranches = userBranches;
        this.years = years;
        this.numbers = numbers;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive (money as text)

    public record CustomerClaimSummary(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
            UUID customerId, String customerName, String claimType, String claimTypeLabel, String invoiceRef,
            String status, int lineCount, String claimedTotal, String creditAmount, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record CustomerClaimPage(List<CustomerClaimSummary> items, int page, int size, long totalItems,
            int totalPages) {
    }

    public record CustomerClaimCustomer(UUID id, String code, String name) {
    }

    public record CustomerClaimLine(int lineNo, UUID itemId, String itemCode, String itemName, String batchNo,
            LocalDate expiryDate, String qty, String rate, String amount, String notes) {
    }

    public record CustomerClaimDetail(UUID id, UUID branchId, String branchName, UUID fyId, String docNo,
            LocalDate docDate, CustomerClaimCustomer customer, String claimType, String claimTypeLabel,
            String invoiceRef, LocalDate invoiceDate, String notes, String status, String claimedTotal,
            String creditNoteNo, LocalDate creditNoteDate, String creditAmount, Instant resolvedAt, Instant closedAt, String closeReason,
            Instant createdAt, long version, List<CustomerClaimLine> lines) {
    }

    public record CustomerClaimBranch(UUID id, String name, String code, boolean headOffice) {
    }

    public record CustomerClaimType(String code, String label) {
    }

    /** What the record-a-claim screen needs: the branches the person may use, the types, the limits, the statuses. */
    public record CustomerClaimOptions(List<CustomerClaimBranch> branches, List<CustomerClaimType> types, int maxLines,
            int notesMaxLength, int lineNotesMaxLength, int batchNoMaxLength, int invoiceRefMaxLength,
            int reasonMaxLength, int creditNoteNoMaxLength, List<String> statuses, CustomerClaimRules.Policy policy) {
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(CustomerClaimDetail claim, boolean replayed) {
    }

    public record NewLine(UUID itemId, String batchNo, LocalDate expiryDate, String qty, String rate, String notes) {
    }

    public record NewClaim(UUID customerId, UUID branchId, String claimType, String invoiceRef, LocalDate invoiceDate,
            String notes, List<NewLine> lines) {
    }

    public record Filters(String status, UUID customerId, UUID branchId, String claimType, String q, LocalDate from,
            LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public CustomerClaimPage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? null : f.q().trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        String status = f.status() == null || f.status().isBlank() ? null : status(f.status()).name();
        String type = f.claimType() == null || f.claimType().isBlank() ? null : claimType(f.claimType());
        CustomerClaimStore.Filter filter = new CustomerClaimStore.Filter(status, f.customerId(), f.branchId(), type,
                search == null ? null : SupplierClaimStore.likePattern(search), f.from(), f.to());
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<CustomerClaimSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(CustomerClaimService::summary).toList();
        return new CustomerClaimPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public CustomerClaimDetail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    @Transactional(readOnly = true)
    public CustomerClaimOptions options() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        return new CustomerClaimOptions(
                usableBranches(tenantId).stream()
                        .map(b -> new CustomerClaimBranch(b.id(), b.name(), b.code(), b.headOffice())).toList(),
                store.claimTypes().stream().map(t -> new CustomerClaimType(t.code(), t.label())).toList(),
                properties.maxLines(), SupplierClaimRules.NOTES_MAX, SupplierClaimRules.LINE_NOTES_MAX,
                CustomerClaimRules.BATCH_NO_MAX, CustomerClaimRules.INVOICE_REF_MAX, SupplierClaimRules.REASON_MAX,
                SupplierClaimRules.CREDIT_NOTE_NO_MAX,
                Arrays.stream(CustomerClaimStatus.values()).map(Enum::name).toList(), policy());
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(NewClaim cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        LocalDate docDate = LocalDate.now(clock);
        String type = claimType(cmd.claimType());
        List<CustomerClaimStore.NewLine> lines = checkLines(cmd.lines());
        checkPolicy(type, cmd.invoiceDate(), lines, docDate);
        String invoiceRef = CustomerClaimRules.invoiceRef(cmd.invoiceRef());
        String notes = notes(cmd.notes());
        CustomerRef customer = activeCustomer(tenantId, cmd.customerId());
        checkItems(cmd.lines());
        UUID branchId = branch(tenantId, cmd.branchId());
        UUID fyId = years.on(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CLAIM_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        BigDecimal total = lines.stream().map(CustomerClaimStore.NewLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        UUID id;
        try {
            id = store.insert(new CustomerClaimStore.NewClaim(tenantId, branchId, fyId, docNo, docDate, customer.id(),
                    type, invoiceRef, cmd.invoiceDate(), notes, total, idempotencyKey, userId, clock.instant()), lines);
        } catch (DuplicateKeyException e) {
            // The same key arrived twice at the same moment: the unique index let one through, return that one.
            Header earlier = idempotencyKey == null ? null
                    : store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return replay(tenantId, earlier, cmd);
        }
        CustomerClaimDetail claim = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_CLAIM, id,
                "Customer claim " + docNo + " from " + customer.name()).after(snapshot(claim)));
        return new Created(claim, false);
    }

    /**
     * Changes an OPEN claim: the customer, the type, the notes and the lines, which are replaced. The number, the claim date
     * and the branch stay, and the person must work at that branch. The same checks as raising it.
     */
    @Transactional
    public CustomerClaimDetail update(UUID id, NewClaim cmd, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header claim = find(tenantId, id, true);
        checkVersion(claim, ifMatch);
        if (!status(claim.status()).canAnswer()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_CUSTOMER_CLAIM_NOT_OPEN",
                    "This claim is already closed, so it can't be changed.");
        }
        branch(tenantId, claim.branchId());
        CustomerClaimDetail before = detail(tenantId, claim);
        String type = claimType(cmd.claimType());
        List<CustomerClaimStore.NewLine> lines = checkLines(cmd.lines());
        checkPolicy(type, cmd.invoiceDate(), lines, claim.docDate());
        String invoiceRef = CustomerClaimRules.invoiceRef(cmd.invoiceRef());
        String notes = notes(cmd.notes());
        if (!claim.customerId().equals(cmd.customerId())) {
            activeCustomer(tenantId, cmd.customerId());
        }
        checkItems(cmd.lines());
        BigDecimal total = lines.stream().map(CustomerClaimStore.NewLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        store.update(tenantId, id, cmd.customerId(), type, invoiceRef, cmd.invoiceDate(), notes, total, lines,
                TenantContext.userId().orElse(null), clock.instant());
        CustomerClaimDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_CLAIM, id,
                "Changed customer claim " + claim.docNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** OPEN to RESOLVED: the credit note that settled the claim. {@code ifMatch} is the version the screen read. */
    @Transactional
    public CustomerClaimDetail resolve(UUID id, String creditNoteNo, LocalDate creditNoteDate, String creditAmount,
            String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header claim = find(tenantId, id, true);
        checkVersion(claim, ifMatch);
        if (!status(claim.status()).canAnswer()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_CUSTOMER_CLAIM_NOT_OPEN",
                    "This claim is already closed, so it can't be changed.");
        }
        String no = SupplierClaimRules.clean(creditNoteNo);
        if (no == null || no.length() > SupplierClaimRules.CREDIT_NOTE_NO_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_NO_INVALID",
                    "Enter the credit note number, up to " + SupplierClaimRules.CREDIT_NOTE_NO_MAX + " characters.")
                    .setProperty("field", "creditNoteNo");
        }
        CustomerClaimRules.checkCreditNoteDate(creditNoteDate, claim.docDate(), LocalDate.now(clock));
        BigDecimal amount = SupplierClaimRules.creditAmount(creditAmount);
        store.markResolved(tenantId, id, no, creditNoteDate, amount, TenantContext.userId().orElse(null),
                clock.instant());
        CustomerClaimDetail after = detail(tenantId, find(tenantId, id, false));
        Map<String, Object> now = statusSnapshot(after.status());
        now.put("creditNoteNo", no);
        now.put("creditNoteDate", creditNoteDate.toString());
        now.put("creditAmount", after.creditAmount());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_CLAIM, id,
                "Resolved customer claim " + claim.docNo() + " with credit note " + no)
                .before(statusSnapshot(claim.status())).after(now));
        return after;
    }

    /** OPEN to REJECTED: we refused the claim; the reason is kept. */
    @Transactional
    public CustomerClaimDetail reject(UUID id, String reasonText, String ifMatch) {
        return close(id, CustomerClaimStatus.REJECTED, reasonText, ifMatch, "Refused customer claim ");
    }

    /** OPEN to CANCELLED, with a reason; the claim stays on record. */
    @Transactional
    public CustomerClaimDetail cancel(UUID id, String reasonText, String ifMatch) {
        return close(id, CustomerClaimStatus.CANCELLED, reasonText, ifMatch, "Cancelled customer claim ");
    }

    // ------------------------------------------------------------------ helpers

    private CustomerClaimDetail close(UUID id, CustomerClaimStatus to, String reasonText, String ifMatch,
            String summary) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header claim = find(tenantId, id, true);
        checkVersion(claim, ifMatch);
        if (!status(claim.status()).canAnswer()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_CUSTOMER_CLAIM_NOT_OPEN",
                    "This claim is already closed, so it can't be changed.");
        }
        String reason = reason(reasonText);
        store.markClosed(tenantId, id, to.name(), reason, TenantContext.userId().orElse(null), clock.instant());
        CustomerClaimDetail after = detail(tenantId, find(tenantId, id, false));
        Map<String, Object> now = statusSnapshot(after.status());
        now.put("closeReason", reason);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_CLAIM, id, summary + claim.docNo())
                .before(statusSnapshot(claim.status())).after(now));
        return after;
    }

    private static String reason(String text) {
        String reason = SupplierClaimRules.clean(text);
        if (reason == null || reason.length() > SupplierClaimRules.REASON_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_REASON_INVALID",
                    "Say why, in up to " + SupplierClaimRules.REASON_MAX + " characters.").setProperty("field", "reason");
        }
        return reason;
    }

    private Created replay(UUID tenantId, Header earlier, NewClaim cmd) {
        if (!earlier.customerId().equals(cmd.customerId()) || earlier.lineCount() != cmd.lines().size()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different customer claim.");
        }
        return new Created(detail(tenantId, earlier), true);
    }

    /** The type must be one of the platform list; returns it as stored (upper case). */
    private String claimType(String text) {
        String wanted = text == null ? "" : text.trim();
        return store.claimTypes().stream().map(CustomerClaimStore.ClaimType::code)
                .filter(c -> c.equalsIgnoreCase(wanted)).findFirst().orElseThrow(() -> new MarunthagamException(
                        HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_TYPE_INVALID", "Choose what the claim is for: "
                        + store.claimTypes().stream().map(CustomerClaimStore.ClaimType::label)
                                .collect(Collectors.joining(", ")) + ".").setProperty("field", "claimType"));
    }

    /** Count, quantity, rate and duplicate checks (no database needed); returns the lines parsed with their amounts. */
    private List<CustomerClaimStore.NewLine> checkLines(List<NewLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_LINES_REQUIRED",
                    "Add at least one medicine to the claim.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_TOO_MANY_LINES",
                    "A claim can have at most " + properties.maxLines() + " lines. Split it into two claims.")
                    .setProperty("field", "lines");
        }
        Set<String> seen = new HashSet<>();
        List<CustomerClaimStore.NewLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            String path = "lines[" + i + "]";
            if (l.itemId() == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_ITEM_REQUIRED",
                        "Choose the medicine.").setProperty("field", path + ".itemId");
            }
            String batchNo = CustomerClaimRules.optionalBatchNo(l.batchNo(), path + ".batchNo");
            BigDecimal qty = SupplierClaimRules.qty(l.qty(), path + ".qty");
            BigDecimal rate = SupplierClaimRules.rate(l.rate(), path + ".rate");
            String lineNotes = SupplierClaimRules.clean(l.notes());
            if (lineNotes != null && lineNotes.length() > SupplierClaimRules.LINE_NOTES_MAX) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_NOTES_INVALID",
                        "Notes can be up to " + SupplierClaimRules.LINE_NOTES_MAX + " characters.")
                        .setProperty("field", path + ".notes");
            }
            if (!seen.add(CustomerClaimRules.lineKey(l.itemId(), batchNo))) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CLAIM_DUPLICATE_BATCH",
                        "This medicine with the same batch is already on the claim. Add its quantity to that line "
                                + "instead.").setProperty("field", path + ".itemId");
            }
            out.add(new CustomerClaimStore.NewLine(l.itemId(), batchNo, l.expiryDate(), qty, rate,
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

    private void checkPolicy(String type, LocalDate invoiceDate, List<CustomerClaimStore.NewLine> lines,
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
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CUSTOMER_CLAIM_INVOICE_DATE_INVALID",
                    "The bill date can't be after today.").setProperty("field", "invoiceDate");
        }
    }

    private static String notes(String text) {
        String t = SupplierClaimRules.clean(text);
        if (t != null && t.length() > SupplierClaimRules.NOTES_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_NOTES_INVALID",
                    "Notes can be up to " + SupplierClaimRules.NOTES_MAX + " characters.").setProperty("field", "notes");
        }
        return t;
    }

    private void checkItems(List<NewLine> lines) {
        for (int i = 0; i < lines.size(); i++) {
            String field = "lines[" + i + "].itemId";
            ItemRef item = catalog.findItem(lines.get(i).itemId()).orElseThrow(() -> new MarunthagamException(
                    HttpStatus.NOT_FOUND, "RETURNS_CLAIM_ITEM_NOT_FOUND", "This medicine doesn't exist.")
                    .setProperty("field", field));
            if (!item.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CLAIM_ITEM_INACTIVE",
                        item.name() + " is not active, so it can't be claimed.").setProperty("field", field);
            }
        }
    }

    private CustomerRef activeCustomer(UUID tenantId, UUID customerId) {
        CustomerRef c = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        if (!c.active() || c.merged()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CUSTOMER_CLAIM_CUSTOMER_INACTIVE",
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
                    () -> new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CLAIM_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_BRANCH_REQUIRED",
                "Choose the branch the claim is recorded at.").setProperty("field", "branchId");
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "RETURNS_CUSTOMER_CLAIM_NOT_FOUND", "This customer claim doesn't exist."));
    }

    private static void checkVersion(Header claim, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != claim.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static CustomerClaimStatus status(String text) {
        return CustomerClaimStatus.parse(text).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                "RETURNS_STATUS_INVALID", "Status must be one of " + Arrays.stream(CustomerClaimStatus.values())
                        .map(Enum::name).collect(Collectors.joining(", ")) + ".").setProperty("field", "status"));
    }

    private CustomerClaimDetail detail(UUID tenantId, Header h) {
        List<CustomerClaimLine> lines = store.lines(tenantId, h.id()).stream()
                .map(l -> new CustomerClaimLine(l.lineNo(), l.itemId(), l.itemCode(), l.itemName(), l.batchNo(),
                        l.expiryDate(), qty(l.qty()), money(l.rate()), money(l.amount()), l.notes()))
                .toList();
        return new CustomerClaimDetail(h.id(), h.branchId(), h.branchName(), h.fyId(), h.docNo(), h.docDate(),
                new CustomerClaimCustomer(h.customerId(), h.customerCode(), h.customerName()), h.claimType(),
                h.claimTypeLabel(), h.invoiceRef(), h.invoiceDate(), h.notes(), h.status(), money(h.claimedTotal()),
                h.creditNoteNo(), h.creditNoteDate(), h.creditAmount() == null ? null : money(h.creditAmount()), h.resolvedAt(),
                h.closedAt(), h.closeReason(), h.createdAt(), h.version(), lines);
    }

    private static CustomerClaimSummary summary(Header h) {
        return new CustomerClaimSummary(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.customerId(),
                h.customerName(), h.claimType(), h.claimTypeLabel(), h.invoiceRef(), h.status(), h.lineCount(),
                money(h.claimedTotal()), h.creditAmount() == null ? null : money(h.creditAmount()), h.version());
    }

    private static String money(BigDecimal v) {
        return v.setScale(SupplierClaimRules.MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static String qty(BigDecimal v) {
        return v.setScale(SupplierClaimRules.QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static Map<String, Object> snapshot(CustomerClaimDetail c) {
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
        for (CustomerClaimLine l : c.lines()) {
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

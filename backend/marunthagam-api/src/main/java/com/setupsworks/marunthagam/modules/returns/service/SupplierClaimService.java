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
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimRules;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaimStatus;
import com.setupsworks.marunthagam.modules.returns.repository.SupplierClaimStore;
import com.setupsworks.marunthagam.modules.returns.repository.SupplierClaimStore.Header;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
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

    public static final String VIEW = "returns.claim.view";
    public static final String MANAGE = "returns.claim.manage";
    /** The number series document type (a platform list row added by V202612081000). */
    static final String DOC_TYPE = "SUPPLIER_CLAIM";
    static final int MIN_SEARCH = 2;

    private final SupplierClaimStore store;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final UserBranches userBranches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final SupplierClaimProperties properties;
    private final Clock clock;

    SupplierClaimService(SupplierClaimStore store, SupplierLookup suppliers, CatalogFacade catalog,
            BranchDirectory branches, UserBranches userBranches, BranchFiscalYear years, NumberSeriesFacade numbers,
            PermissionChecker permissions, AuditRecorder audit, SupplierClaimProperties properties, Clock clock) {
        this.store = store;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.branches = branches;
        this.userBranches = userBranches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive (money as text)

    public record SupplierClaimSummary(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
            UUID supplierId, String supplierName, String claimType, String claimTypeLabel, String status, int lineCount,
            String claimedTotal, String creditAmount, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record SupplierClaimPage(List<SupplierClaimSummary> items, int page, int size, long totalItems,
            int totalPages) {
    }

    public record SupplierClaimSupplier(UUID id, String code, String name) {
    }

    public record SupplierClaimLine(int lineNo, UUID itemId, String itemCode, String itemName, String batchNo,
            LocalDate expiryDate, boolean expired, String qty, String rate, String amount, String notes) {
    }

    public record SupplierClaimDetail(UUID id, UUID branchId, String branchName, UUID fyId, String docNo,
            LocalDate docDate, SupplierClaimSupplier supplier, String claimType, String claimTypeLabel, String notes,
            String status, String claimedTotal, Instant submittedAt, String creditNoteNo, LocalDate creditNoteDate,
            String creditAmount, Instant settledAt, Instant closedAt, String closeReason, Instant createdAt,
            long version, List<SupplierClaimLine> lines) {
    }

    public record SupplierClaimBranch(UUID id, String name, String code, boolean headOffice) {
    }

    public record SupplierClaimType(String code, String label) {
    }

    /** What the raise-a-claim screen needs: the branches the person may use, the types, the limits, the statuses. */
    public record SupplierClaimOptions(List<SupplierClaimBranch> branches, List<SupplierClaimType> types, int maxLines,
            int notesMaxLength, int lineNotesMaxLength, int batchNoMaxLength, int reasonMaxLength,
            int creditNoteNoMaxLength, List<String> statuses) {
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(SupplierClaimDetail claim, boolean replayed) {
    }

    public record NewLine(UUID itemId, String batchNo, LocalDate expiryDate, String qty, String rate, String notes) {
    }

    public record NewClaim(UUID supplierId, UUID branchId, String claimType, String notes, List<NewLine> lines) {
    }

    public record Filters(String status, UUID supplierId, UUID branchId, String claimType, String q, LocalDate from,
            LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public SupplierClaimPage list(Filters f, int page, int size) {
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
        SupplierClaimStore.Filter filter = new SupplierClaimStore.Filter(status, f.supplierId(), f.branchId(), type,
                search == null ? null : SupplierClaimStore.likePattern(search), f.from(), f.to());
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<SupplierClaimSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(SupplierClaimService::summary).toList();
        return new SupplierClaimPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public SupplierClaimDetail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    @Transactional(readOnly = true)
    public SupplierClaimOptions options() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        return new SupplierClaimOptions(
                usableBranches(tenantId).stream()
                        .map(b -> new SupplierClaimBranch(b.id(), b.name(), b.code(), b.headOffice())).toList(),
                store.claimTypes().stream().map(t -> new SupplierClaimType(t.code(), t.label())).toList(),
                properties.maxLines(), SupplierClaimRules.NOTES_MAX, SupplierClaimRules.LINE_NOTES_MAX,
                SupplierClaimRules.BATCH_NO_MAX, SupplierClaimRules.REASON_MAX, SupplierClaimRules.CREDIT_NOTE_NO_MAX,
                Arrays.stream(SupplierClaimStatus.values()).map(Enum::name).toList());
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
        List<SupplierClaimStore.NewLine> lines = checkLines(cmd.lines());
        String notes = notes(cmd.notes());
        SupplierRef supplier = activeSupplier(tenantId, cmd.supplierId());
        checkItems(cmd.lines());
        UUID branchId = branch(tenantId, cmd.branchId());
        UUID fyId = years.on(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CLAIM_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        BigDecimal total = lines.stream().map(SupplierClaimStore.NewLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        UUID id;
        try {
            id = store.insert(new SupplierClaimStore.NewClaim(tenantId, branchId, fyId, docNo, docDate, supplier.id(),
                    type, notes, total, idempotencyKey, userId, clock.instant()), lines);
        } catch (DuplicateKeyException e) {
            // The same key arrived twice at the same moment: the unique index let one through, return that one.
            Header earlier = idempotencyKey == null ? null
                    : store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return replay(tenantId, earlier, cmd);
        }
        SupplierClaimDetail claim = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUPPLIER_CLAIM, id,
                "Supplier claim " + docNo + " on " + supplier.name()).after(snapshot(claim)));
        return new Created(claim, false);
    }

    /**
     * Changes an OPEN claim: the supplier, the type, the notes and the lines, which are replaced. The number, the claim date
     * and the branch stay, and the person must work at that branch. The same checks as raising it.
     */
    @Transactional
    public SupplierClaimDetail update(UUID id, NewClaim cmd, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header claim = find(tenantId, id, true);
        checkVersion(claim, ifMatch);
        if (!status(claim.status()).canSubmit()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_CLAIM_NOT_EDITABLE",
                    "Only a claim that has not been sent to the supplier can be changed.");
        }
        branch(tenantId, claim.branchId());
        SupplierClaimDetail before = detail(tenantId, claim);
        String type = claimType(cmd.claimType());
        List<SupplierClaimStore.NewLine> lines = checkLines(cmd.lines());
        String notes = notes(cmd.notes());
        if (!claim.supplierId().equals(cmd.supplierId())) {
            activeSupplier(tenantId, cmd.supplierId());
        }
        checkItems(cmd.lines());
        BigDecimal total = lines.stream().map(SupplierClaimStore.NewLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        store.update(tenantId, id, cmd.supplierId(), type, notes, total, lines,
                TenantContext.userId().orElse(null), clock.instant());
        SupplierClaimDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER_CLAIM, id,
                "Changed supplier claim " + claim.docNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** OPEN to SUBMITTED: the claim went to the supplier. {@code ifMatch} is the version the screen read. */
    @Transactional
    public SupplierClaimDetail submit(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header claim = find(tenantId, id, true);
        checkVersion(claim, ifMatch);
        if (!status(claim.status()).canSubmit()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_CLAIM_NOT_SUBMITTABLE",
                    "Only a claim that is still open can be marked as sent to the supplier.");
        }
        store.markSubmitted(tenantId, id, TenantContext.userId().orElse(null), clock.instant());
        SupplierClaimDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER_CLAIM, id,
                "Sent supplier claim " + claim.docNo() + " to the supplier")
                .before(statusSnapshot(claim.status())).after(statusSnapshot(after.status())));
        return after;
    }

    /** SUBMITTED to SETTLED: the supplier's credit note arrived. */
    @Transactional
    public SupplierClaimDetail settle(UUID id, String creditNoteNo, LocalDate creditNoteDate, String creditAmount,
            String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header claim = find(tenantId, id, true);
        checkVersion(claim, ifMatch);
        if (!status(claim.status()).canAnswer()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_CLAIM_NOT_ANSWERABLE",
                    "A credit note can only be recorded for a claim that was sent to the supplier and is still waiting.");
        }
        String no = SupplierClaimRules.clean(creditNoteNo);
        if (no == null || no.length() > SupplierClaimRules.CREDIT_NOTE_NO_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_CREDIT_NO_INVALID",
                    "Enter the credit note number, up to " + SupplierClaimRules.CREDIT_NOTE_NO_MAX + " characters.")
                    .setProperty("field", "creditNoteNo");
        }
        SupplierClaimRules.checkCreditNoteDate(creditNoteDate, claim.docDate(), LocalDate.now(clock));
        BigDecimal amount = SupplierClaimRules.creditAmount(creditAmount);
        store.markSettled(tenantId, id, no, creditNoteDate, amount, TenantContext.userId().orElse(null),
                clock.instant());
        SupplierClaimDetail after = detail(tenantId, find(tenantId, id, false));
        Map<String, Object> was = statusSnapshot(claim.status());
        Map<String, Object> now = statusSnapshot(after.status());
        now.put("creditNoteNo", no);
        now.put("creditNoteDate", creditNoteDate.toString());
        now.put("creditAmount", after.creditAmount());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER_CLAIM, id,
                "Recorded the credit note " + no + " for supplier claim " + claim.docNo()).before(was).after(now));
        return after;
    }

    /** SUBMITTED to REJECTED: the supplier refused the claim; the reason is kept. */
    @Transactional
    public SupplierClaimDetail reject(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header claim = find(tenantId, id, true);
        checkVersion(claim, ifMatch);
        if (!status(claim.status()).canAnswer()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_CLAIM_NOT_ANSWERABLE",
                    "Only a claim that was sent to the supplier and is still waiting can be marked as refused.");
        }
        return close(tenantId, claim, SupplierClaimStatus.REJECTED, reason(reasonText), "Marked supplier claim "
                + claim.docNo() + " as refused by the supplier");
    }

    /** OPEN to CANCELLED, with a reason; the claim stays on record. */
    @Transactional
    public SupplierClaimDetail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header claim = find(tenantId, id, true);
        checkVersion(claim, ifMatch);
        if (!status(claim.status()).canCancel()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_CLAIM_NOT_CANCELLABLE",
                    "Only a claim that has not been sent to the supplier can be cancelled.");
        }
        return close(tenantId, claim, SupplierClaimStatus.CANCELLED, reason(reasonText),
                "Cancelled supplier claim " + claim.docNo());
    }

    // ------------------------------------------------------------------ helpers

    private SupplierClaimDetail close(UUID tenantId, Header claim, SupplierClaimStatus to, String reason,
            String summary) {
        store.markClosed(tenantId, claim.id(), to.name(), reason, TenantContext.userId().orElse(null), clock.instant());
        SupplierClaimDetail after = detail(tenantId, find(tenantId, claim.id(), false));
        Map<String, Object> now = statusSnapshot(after.status());
        now.put("closeReason", reason);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER_CLAIM, claim.id(), summary)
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
        if (!earlier.supplierId().equals(cmd.supplierId()) || earlier.lineCount() != cmd.lines().size()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different supplier claim.");
        }
        return new Created(detail(tenantId, earlier), true);
    }

    /** The type must be one of the platform list; returns it as stored (upper case). */
    private String claimType(String text) {
        String wanted = text == null ? "" : text.trim();
        return store.claimTypes().stream().map(SupplierClaimStore.ClaimType::code)
                .filter(c -> c.equalsIgnoreCase(wanted)).findFirst().orElseThrow(() -> new MarunthagamException(
                        HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_TYPE_INVALID", "Choose what the claim is for: "
                        + store.claimTypes().stream().map(SupplierClaimStore.ClaimType::label)
                                .collect(Collectors.joining(" or ")) + ".").setProperty("field", "claimType"));
    }

    /** Count, quantity, rate and duplicate checks (no database needed); returns the lines parsed with their amounts. */
    private List<SupplierClaimStore.NewLine> checkLines(List<NewLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_LINES_REQUIRED",
                    "Add at least one batch to the claim.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_TOO_MANY_LINES",
                    "A claim can have at most " + properties.maxLines() + " lines. Split it into two claims.")
                    .setProperty("field", "lines");
        }
        Set<String> seen = new HashSet<>();
        List<SupplierClaimStore.NewLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            String path = "lines[" + i + "]";
            if (l.itemId() == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_ITEM_REQUIRED",
                        "Choose the medicine.").setProperty("field", path + ".itemId");
            }
            String batchNo = SupplierClaimRules.batchNo(l.batchNo(), path + ".batchNo");
            if (l.expiryDate() == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_EXPIRY_REQUIRED",
                        "Enter the expiry date.").setProperty("field", path + ".expiryDate");
            }
            BigDecimal qty = SupplierClaimRules.qty(l.qty(), path + ".qty");
            BigDecimal rate = SupplierClaimRules.rate(l.rate(), path + ".rate");
            String lineNotes = SupplierClaimRules.clean(l.notes());
            if (lineNotes != null && lineNotes.length() > SupplierClaimRules.LINE_NOTES_MAX) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_CLAIM_NOTES_INVALID",
                        "Notes can be up to " + SupplierClaimRules.LINE_NOTES_MAX + " characters.")
                        .setProperty("field", path + ".notes");
            }
            if (!seen.add(SupplierClaimRules.lineKey(l.itemId(), batchNo, l.expiryDate()))) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CLAIM_DUPLICATE_BATCH",
                        "This medicine with the same batch and expiry is already on the claim. Add its quantity to "
                                + "that line instead.").setProperty("field", path + ".batchNo");
            }
            out.add(new SupplierClaimStore.NewLine(l.itemId(), batchNo, l.expiryDate(), qty, rate,
                    SupplierClaimRules.amount(qty, rate), lineNotes));
        }
        return out;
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

    private SupplierRef activeSupplier(UUID tenantId, UUID supplierId) {
        SupplierRef s = suppliers.find(tenantId, supplierId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!s.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CLAIM_SUPPLIER_INACTIVE",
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
                "Choose the branch the claim is raised from.").setProperty("field", "branchId");
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "RETURNS_CLAIM_NOT_FOUND", "This supplier claim doesn't exist."));
    }

    private static void checkVersion(Header claim, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != claim.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static SupplierClaimStatus status(String text) {
        return SupplierClaimStatus.parse(text).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                "RETURNS_STATUS_INVALID", "Status must be one of " + Arrays.stream(SupplierClaimStatus.values())
                        .map(Enum::name).collect(Collectors.joining(", ")) + ".").setProperty("field", "status"));
    }

    private SupplierClaimDetail detail(UUID tenantId, Header h) {
        List<SupplierClaimLine> lines = store.lines(tenantId, h.id()).stream()
                .map(l -> new SupplierClaimLine(l.lineNo(), l.itemId(), l.itemCode(), l.itemName(), l.batchNo(),
                        l.expiryDate(), l.expiryDate().isBefore(h.docDate()), qty(l.qty()), money(l.rate()),
                        money(l.amount()), l.notes()))
                .toList();
        return new SupplierClaimDetail(h.id(), h.branchId(), h.branchName(), h.fyId(), h.docNo(), h.docDate(),
                new SupplierClaimSupplier(h.supplierId(), h.supplierCode(), h.supplierName()), h.claimType(),
                h.claimTypeLabel(), h.notes(), h.status(), money(h.claimedTotal()), h.submittedAt(), h.creditNoteNo(),
                h.creditNoteDate(), h.creditAmount() == null ? null : money(h.creditAmount()), h.settledAt(),
                h.closedAt(), h.closeReason(), h.createdAt(), h.version(), lines);
    }

    private static SupplierClaimSummary summary(Header h) {
        return new SupplierClaimSummary(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.supplierId(),
                h.supplierName(), h.claimType(), h.claimTypeLabel(), h.status(), h.lineCount(),
                money(h.claimedTotal()), h.creditAmount() == null ? null : money(h.creditAmount()), h.version());
    }

    private static String money(BigDecimal v) {
        return v.setScale(SupplierClaimRules.MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static String qty(BigDecimal v) {
        return v.setScale(SupplierClaimRules.QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static Map<String, Object> snapshot(SupplierClaimDetail c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", c.docNo());
        m.put("status", c.status());
        m.put("claimType", c.claimType());
        m.put("branchId", c.branchId().toString());
        m.put("supplierId", c.supplier().id().toString());
        m.put("docDate", c.docDate().toString());
        m.put("claimedTotal", c.claimedTotal());
        List<Map<String, String>> lines = new ArrayList<>();
        for (SupplierClaimLine l : c.lines()) {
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

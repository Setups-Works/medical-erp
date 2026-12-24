package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillRules;
import com.setupsworks.marunthagam.modules.sales.repository.QuotationStore;
import com.setupsworks.marunthagam.modules.sales.repository.QuotationStore.Header;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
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

    public static final String VIEW = "sales.quotation.view";
    public static final String MANAGE = "sales.quotation.manage";
    private static final String SERIES = "QT";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int NOTES_MAX = 300;
    private static final int REASON_MAX = 200;
    private static final List<String> STATUSES = List.of("OPEN", "EXPIRED", "CONVERTED", "CANCELLED");

    @Schema(name = "QuotationBranch")
    public record BranchOption(UUID id, String name) {
    }

    @Schema(name = "QuotationOptions")
    public record Options(List<BranchOption> branches, List<String> statuses, int defaultValidityDays, int maxValidityDays, int maxLines, int notesMaxLength, int reasonMaxLength, boolean canManage) {
    }

    @Schema(name = "QuotationSummary")
    public record Summary(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, LocalDate validUntil, String customerName, String status, int lineCount, String grandTotal,
            String convertedDocNo, long version) {
    }

    @Schema(name = "QuotationPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "QuotationLine")
    public record LineView(int lineNo, UUID itemId, String itemName, String packLabel, String hsnCode, String qty, String looseQty, String mrp, String rate, String discountPct, String gstRate,
            String taxable, String tax, String total) {
    }

    @Schema(name = "QuotationDetail")
    public record Detail(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, LocalDate validUntil, UUID partyId, String customerName, String notes, String billDiscountPct,
            String status, String subtotal, String discount, String taxable, String tax, String roundOff, String grandTotal, UUID convertedInvoiceId, String convertedDocNo, Instant convertedAt,
            String cancelReason, long version, List<LineView> lines) {
    }

    public record NewLine(UUID itemId, String qty, String looseQty, String discountPct) {
    }

    public record NewQuotation(UUID branchId, UUID partyId, String customerName, String notes, LocalDate validUntil, String billDiscountPct, List<NewLine> lines) {
    }

    @Schema(name = "QuotationConverted")
    public record Converted(Detail quotation, UUID invoiceId, String invoiceNo, String grandTotal, boolean priceChanged) {
    }

    private final QuotationStore store;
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

    QuotationService(QuotationStore store, QuotationProperties properties, PosBillService pos, CustomerLookup customers, BranchDirectory branches, BranchAccess branchAccess, BranchFiscalYear years,
            NumberSeriesFacade numbers, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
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
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        return new Options(branches.branches(tenantId).stream().filter(b -> mine.contains(b.id())).map(b -> new BranchOption(b.id(), b.name())).toList(), STATUSES, properties.defaultValidityDays(),
                properties.maxValidityDays(), properties.maxLines(), NOTES_MAX, REASON_MAX, permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public Page list(String status, UUID branchId, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !STATUSES.contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_QUOTATION_STATUS_INVALID", "Status must be one of " + String.join(", ", STATUSES) + " or ALL.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_QUOTATION_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        Set<UUID> mine = mine(tenantId);
        if (branchId != null && !mine.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_QUOTATION_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        String like = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        QuotationStore.Filter f = new QuotationStore.Filter(branchId != null ? Set.of(branchId) : mine, st, like, today());
        long total = store.count(tenantId, f);
        long offset = (long) page * size;
        List<Summary> rows = offset >= total ? List.of() : store.page(tenantId, f, (int) offset, size).stream()
                .map(h -> new Summary(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.validUntil(), h.customerName(), status(h), (int) h.lineCount(), money(h.grandTotal()), h.convertedDocNo(),
                        h.version())).toList();
        return new Page(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Detail create(NewQuotation cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return detail(tenantId, earlier);
            }
        }
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_QUOTATION_LINES_REQUIRED", "Add at least one medicine to the quotation.").setProperty("field", "lines");
        }
        if (cmd.lines().size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_QUOTATION_TOO_MANY_LINES", "A quotation can have up to " + properties.maxLines() + " lines.").setProperty("field", "lines");
        }
        UUID branchId = usableBranch(tenantId, cmd.branchId());
        CustomerRef customer = cmd.partyId() == null ? null : customers.find(tenantId, cmd.partyId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_QUOTATION_PARTY_NOT_FOUND",
                "This customer doesn't exist.").setProperty("field", "partyId"));
        if (customer != null && !customer.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_QUOTATION_PARTY_INACTIVE", customer.name() + " is not active.").setProperty("field", "partyId");
        }
        String customerName = customer != null ? customer.name() : HeldBillRules.text(cmd.customerName(), HeldBillRules.CUSTOMER_NAME_MAX, "SALES_QUOTATION_CUSTOMER_NAME_INVALID", "customerName", "customer name");
        String notes = HeldBillRules.text(cmd.notes(), NOTES_MAX, "SALES_QUOTATION_NOTES_INVALID", "notes", "notes");
        LocalDate today = today();
        LocalDate validUntil = cmd.validUntil() == null ? today.plusDays(properties.defaultValidityDays()) : cmd.validUntil();
        if (validUntil.isBefore(today) || ChronoUnit.DAYS.between(today, validUntil) > properties.maxValidityDays()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_QUOTATION_VALIDITY_INVALID", "Pick a date from today up to " + properties.maxValidityDays() + " days ahead.").setProperty("field", "validUntil");
        }
        // Priced and taxed by the counter bill's engine (refuses an unknown medicine, a bad quantity or a discount over the limit with the POS's own messages).
        PosBillService.PosQuote quote = pos.quote(pos.withEarliestBatches(toBill(branchId, cmd.partyId(), customerName, cmd.billDiscountPct(), cmd.lines())), null);
        UUID fyId = years.on(branchId, today).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_QUOTATION_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(branchId, SERIES, fyId, null).number();
        var t = quote.totals();
        List<QuotationStore.Line> lines = new ArrayList<>();
        int no = 1;
        for (var l : quote.lines()) {
            lines.add(new QuotationStore.Line(no++, l.itemId(), l.itemName(), l.packLabel(), l.hsnCode(), n(l.qty()), n(l.looseQty()), n(l.mrp()), n(l.rate()), n(l.discountPct()), n(l.gstRate()),
                    n(l.taxable()), n(l.gst()).add(n(l.cess())), n(l.total())));
        }
        UUID id = Uuids.v7();
        BigDecimal billDiscount = cmd.billDiscountPct() == null || cmd.billDiscountPct().isBlank() ? BigDecimal.ZERO : n(cmd.billDiscountPct());
        try {
            store.insert(new QuotationStore.NewHeader(id, tenantId, branchId, fyId, docNo, today, validUntil, customer == null ? null : customer.id(), customerName, notes, billDiscount, n(t.subTotal()),
                    n(t.itemDiscount()).add(n(t.billDiscount())), n(t.taxable()), n(t.cgst()).add(n(t.sgst())).add(n(t.igst())).add(n(t.cess())), n(t.roundOff()), n(t.grandTotal()), idempotencyKey, userId,
                    clock.instant()), lines);
        } catch (DuplicateKeyException e) {
            Header earlier = idempotencyKey == null ? null : store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return detail(tenantId, earlier);
        }
        Detail made = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.QUOTATION, id, "Quotation " + docNo + (customerName == null ? "" : " for " + customerName) + ", total " + made.grandTotal()));
        return made;
    }

    @Transactional
    public Detail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = find(tenantId, id, true);
        if (!"OPEN".equals(h.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_QUOTATION_NOT_OPEN", "Only an open quotation can be cancelled. This one is " + h.status().toLowerCase(Locale.ROOT) + ".");
        }
        checkVersion(h, ifMatch);
        String reason = reasonText == null ? "" : reasonText.trim().replaceAll("\\s+", " ");
        if (reason.length() < 3 || reason.length() > REASON_MAX || reason.chars().anyMatch(Character::isISOControl)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_QUOTATION_REASON_INVALID", "Give a reason of 3 to " + REASON_MAX + " characters.").setProperty("field", "reason");
        }
        store.markCancelled(tenantId, id, reason, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.QUOTATION, id, "Cancelled quotation " + h.docNo() + ": " + reason));
        return detail(tenantId, find(tenantId, id, false));
    }

    /** Posts a POS bill from the quotation (today's price, tax and stock) with the given payments and closes the quotation. */
    @Transactional
    public Converted convert(UUID id, List<PosBillService.NewPayment> payments, List<String> safetyConfirmed, UUID billKey, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = find(tenantId, id, true);
        if (!"OPEN".equals(h.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_QUOTATION_NOT_OPEN", "Only an open quotation can be converted. This one is " + h.status().toLowerCase(Locale.ROOT)
                    + (h.convertedDocNo() == null ? "." : " into bill " + h.convertedDocNo() + "."));
        }
        checkVersion(h, ifMatch);
        if (h.validUntil().isBefore(today())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_QUOTATION_EXPIRED", "This quotation expired on " + h.validUntil() + ". Make a new one.");
        }
        if (billKey == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_IDEMPOTENCY_KEY_REQUIRED", "Send an Idempotency-Key so a retry can't bill twice.");
        }
        List<NewLine> lines = store.lines(tenantId, id).stream().map(l -> new NewLine(l.itemId(), orNull(l.qty()), orNull(l.looseQty()), orNull(l.discountPct()))).toList();
        PosBillService.NewBill bill = new PosBillService.NewBill(h.branchId(), h.partyId(), h.partyId() == null ? h.customerName() : null, null, orNull(h.billDiscountPct()),
                lines.stream().map(l -> new PosBillService.NewLine(l.itemId(), null, l.qty(), l.looseQty(), l.discountPct(), null)).toList(), payments);
        PosBillService.PosBill posted = pos.post(pos.withEarliestBatches(bill).withSafetyConfirmed(safetyConfirmed), billKey);
        store.markConverted(tenantId, id, posted.id(), posted.docNo(), TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.QUOTATION, id, "Converted quotation " + h.docNo() + " to bill " + posted.docNo()));
        boolean changed = new BigDecimal(posted.grandTotal()).compareTo(h.grandTotal()) != 0;
        return new Converted(detail(tenantId, find(tenantId, id, false)), posted.id(), posted.docNo(), posted.grandTotal(), changed);
    }

    // ------------------------------------------------------------------ helpers

    private PosBillService.NewBill toBill(UUID branchId, UUID partyId, String customerName, String billDiscountPct, List<NewLine> lines) {
        return new PosBillService.NewBill(branchId, partyId, partyId == null ? customerName : null, null, billDiscountPct == null || billDiscountPct.isBlank() ? null : billDiscountPct,
                lines.stream().map(l -> new PosBillService.NewLine(l.itemId(), null, l.qty(), l.looseQty(), l.discountPct(), null)).toList(), List.of());
    }

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        Set<UUID> mine = mine(tenantId);
        if (wanted == null && mine.size() == 1) {
            return mine.iterator().next();
        }
        if (wanted == null || !mine.contains(wanted)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_QUOTATION_BRANCH_INVALID", "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        return wanted;
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        Header h = store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_QUOTATION_NOT_FOUND", "This quotation doesn't exist."));
        if (!mine(tenantId).contains(h.branchId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_QUOTATION_NOT_FOUND", "This quotation doesn't exist.");
        }
        return h;
    }

    private static void checkVersion(Header h, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != h.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private String status(Header h) {
        return "OPEN".equals(h.status()) && h.validUntil().isBefore(today()) ? "EXPIRED" : h.status();
    }

    private Detail detail(UUID tenantId, Header h) {
        List<LineView> lines = store.lines(tenantId, h.id()).stream().map(l -> new LineView(l.lineNo(), l.itemId(), l.itemName(), l.packLabel(), l.hsnCode(), plain(l.qty()), plain(l.looseQty()),
                money(l.mrp()), money(l.rate()), plain(l.discountPct()), plain(l.gstRate()), money(l.taxable()), money(l.tax()), money(l.total()))).toList();
        return new Detail(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.validUntil(), h.partyId(), h.customerName(), h.notes(), plain(h.billDiscountPct()), status(h), money(h.subtotal()),
                money(h.discount()), money(h.taxable()), money(h.tax()), money(h.roundOff()), money(h.grandTotal()), h.convertedInvoiceId(), h.convertedDocNo(), h.convertedAt(), h.cancelReason(), h.version(), lines);
    }

    private static BigDecimal n(String v) {
        return v == null || v.isBlank() ? BigDecimal.ZERO : new BigDecimal(v);
    }

    /** A zero is sent as nothing, as the counter does (a loose quantity of 0 would be a loose sale). */
    private static String orNull(BigDecimal v) {
        return v.signum() == 0 ? null : plain(v);
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}

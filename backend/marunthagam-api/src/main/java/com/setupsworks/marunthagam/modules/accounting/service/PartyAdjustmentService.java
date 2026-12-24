package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.accounting.api.PartyBalances;
import com.setupsworks.marunthagam.modules.accounting.repository.PartyAdjustmentStore;
import com.setupsworks.marunthagam.modules.accounting.repository.PartyAdjustmentStore.NewRow;
import com.setupsworks.marunthagam.modules.accounting.repository.PartyAdjustmentStore.Row;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contra vouchers (PTY-25) and interest debit notes (PTY-29). Each posts its voucher in its own transaction and is
 * never edited: a reversal posts the mirror voucher. Both are OFF until their tenant setting is on, because the rules
 * are not confirmed by a CA (R-35, R-06).
 * <ul>
 * <li>Contra: a business that is both customer and supplier (linked on the party page). Dr the supplier's ledger, Cr
 * the customer's, for at most what they owe us and what we owe them, less what earlier contras already set off.</li>
 * <li>Interest note: Dr the customer's ledger, Cr Interest Income, for the interest on overdue invoices that earlier
 * (not reversed) notes have not charged yet. GST on interest is not worked out (R-06 awaits sign-off).</li>
 * </ul>
 */
@Service
public class PartyAdjustmentService {

    public static final String VIEW = "accounting.adjustment.view";
    public static final String MANAGE = "accounting.adjustment.manage";
    static final String CONTRA = "CONTRA";
    static final String INTEREST_NOTE = "INTEREST_NOTE";
    private static final String SOURCE = "PARTY_ADJUSTMENT";
    private static final BigDecimal LIMIT = new BigDecimal("100000000000000");
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final PartyAdjustmentStore store;
    private final VoucherStore vouchers;
    private final PartyBalances balances;
    private final SupplierLookup suppliers;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final BranchDirectory branches;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final AuditRecorder audit;
    private final Clock clock;
    private final PostingRuleService rules;

    PartyAdjustmentService(PartyAdjustmentStore store, VoucherStore vouchers, PartyBalances balances,
            SupplierLookup suppliers, SettingsFacade settings, PermissionChecker permissions, BranchDirectory branches,
            FinancialYearLookup years, NumberSeriesFacade numbers, AuditRecorder audit, Clock clock, PostingRuleService rules) {
        this.rules = rules;
        this.store = store;
        this.vouchers = vouchers;
        this.balances = balances;
        this.suppliers = suppliers;
        this.settings = settings;
        this.permissions = permissions;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ views

    @Schema(name = "PartyAdjustmentLine")
    public record LineView(String docNo, LocalDate dueDate, String openAmount, long daysOverdue, String interest) {
    }

    @Schema(name = "PartyAdjustment")
    public record View(UUID id, String kind, String docNo, LocalDate docDate, UUID branchId, String branchName,
            UUID customerId, String customerName, UUID supplierId, String supplierName, String amount, String status,
            String narration, LocalDate interestAsOf, String interestPct, String interestBasis, List<LineView> lines,
            Instant reversedAt, String reversalReason, List<String> notes) {
    }

    @Schema(name = "PartyAdjustmentList")
    public record Page(List<View> items, boolean enabled) {
    }

    /** {@code replayed}: the same Idempotency-Key was used before; the earlier document is returned. */
    public record Created(View view, boolean replayed) {
    }

    @Schema(name = "ContraAvailable")
    public record Available(UUID customerId, String customerName, UUID supplierId, String supplierName, LocalDate asOf,
            String receivable, String payable, String alreadySetOff, String available) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public Page list(String kind, UUID customerId) {
        permissions.require(VIEW);
        if (kind != null && !CONTRA.equals(kind) && !INTEREST_NOTE.equals(kind)) {
            throw bad("ACCOUNTING_ADJUSTMENT_KIND", "Choose CONTRA or INTEREST_NOTE.", "kind");
        }
        UUID tenantId = TenantContext.requireTenantId();
        // "enabled": the tenant setting of the kind asked for, so a screen can hide what is switched off.
        boolean on = CONTRA.equals(kind) ? settings.flag("party.contra_enabled")
                : INTEREST_NOTE.equals(kind) && settings.flag("party.interest_note_enabled");
        return new Page(store.list(tenantId, kind, customerId, 200).stream().map(this::view).toList(), on);
    }

    @Transactional(readOnly = true)
    public View get(UUID id) {
        permissions.require(VIEW);
        return view(store.find(TenantContext.requireTenantId(), id).orElseThrow(PartyAdjustmentService::notFound));
    }

    /** How much of a linked business's two balances can still be set off. */
    @Transactional(readOnly = true)
    public Available available(UUID partyId, LocalDate asOf) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate day = asOf == null ? today() : asOf;
        var l = balances.contraLimits(tenantId, partyId, day).orElseThrow(PartyAdjustmentService::notLinked);
        BigDecimal done = store.postedTotal(tenantId, l.customerId(), CONTRA);
        return new Available(l.customerId(), l.customerName(), l.supplierId(), l.supplierName(), day, money(l.receivable()),
                money(l.payable()), money(done), money(room(l, done)));
    }

    // ------------------------------------------------------------------ contra

    @Transactional
    public Created contra(UUID partyId, UUID branchId, LocalDate date, String amountText, String narration, String key) {
        permissions.require(MANAGE);
        if (!settings.flag("party.contra_enabled")) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_CONTRA_OFF",
                    "Setting one balance against the other is switched off. Turn it on in Settings first.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        BigDecimal amount = amount(amountText);
        String note = text(narration, "narration");
        LocalDate day = date == null ? today() : date;
        if (day.isAfter(today())) {
            throw bad("ACCOUNTING_DATE_INVALID", "The date can't be in the future.", "date");
        }
        String hash = hash(CONTRA, partyId, branchId, day, amount.toPlainString(), note);
        Optional<Created> replay = replay(tenantId, userId, key, hash);
        if (replay.isPresent()) {
            return replay.get();
        }
        store.lock("party_adjustment:party:" + tenantId + ":" + partyId);
        var l = balances.contraLimits(tenantId, partyId, day).orElseThrow(PartyAdjustmentService::notLinked);
        // Both ids of the pair share one lock, so a contra from either side cannot race.
        store.lock("party_adjustment:party:" + tenantId + ":" + l.customerId());
        BigDecimal room = room(l, store.postedTotal(tenantId, l.customerId(), CONTRA));
        if (amount.compareTo(room) > 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_CONTRA_EXCEEDS", room.signum() == 0
                    ? "There is nothing to set off: one side of this business owes nothing."
                    : "You can set off at most " + money(room) + ".").setProperty("field", "amount");
        }
        var supplier = suppliers.find(tenantId, l.supplierId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        UUID branch = branch(tenantId, branchId);
        var fy = years.forBranchOn(branch, day).orElseThrow(PartyAdjustmentService::noYear);
        String docNo = numbers.next(branch, "CNT", fy.id(), null).number();
        Instant now = clock.instant();
        UUID id = Uuids.v7();
        store.insert(tenantId, new NewRow(id, branch, fy.id(), CONTRA, docNo, day, l.customerId(), l.supplierId(), amount,
                null, null, null, null, note, key, key == null ? null : hash), userId, now);
        UUID supplierLedger = vouchers.partyLedger(tenantId, supplier.id(), PurchaseVoucherPoster.supplierCode(supplier),
                supplier.name(), userId, now);
        UUID customerLedger = customerLedger(tenantId, l.customerId(), l.customerName(), userId, now);
        postVoucher(tenantId, branch, "CONTRA", day, id, "Contra " + docNo,
                List.of(new Entry(supplierLedger, "DR", amount), new Entry(customerLedger, "CR", amount)), userId, now);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("docNo", docNo);
        after.put("customerId", l.customerId());
        after.put("supplierId", l.supplierId());
        after.put("amount", amount.toPlainString());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PARTY_ADJUSTMENT, id,
                "Contra " + docNo + " of " + money(amount) + " between " + l.customerName() + " and " + l.supplierName())
                .after(after));
        return new Created(view(store.find(tenantId, id).orElseThrow(PartyAdjustmentService::notFound)), false);
    }

    // ------------------------------------------------------------------ interest note

    @Transactional
    public Created interestNote(UUID customerId, UUID branchId, LocalDate asOf, String narration, String key) {
        permissions.require(MANAGE);
        if (!settings.flag("party.interest_note_enabled")) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_INTEREST_NOTE_OFF",
                    "Interest debit notes are switched off. Turn them on in Settings first.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        String note = text(narration, "narration");
        LocalDate day = asOf == null ? today() : asOf;
        if (day.isAfter(today())) {
            throw bad("ACCOUNTING_DATE_INVALID", "The date can't be in the future.", "asOf");
        }
        String hash = hash(INTEREST_NOTE, customerId, branchId, day, "", note);
        Optional<Created> replay = replay(tenantId, userId, key, hash);
        if (replay.isPresent()) {
            return replay.get();
        }
        store.lock("party_adjustment:party:" + tenantId + ":" + customerId);
        var f = balances.interest(tenantId, customerId, day);
        // What earlier notes charged is not charged twice: the note is the interest worked out now less what is already billed.
        BigDecimal already = store.postedTotal(tenantId, customerId, INTEREST_NOTE);
        BigDecimal amount = f.totalInterest().subtract(already).setScale(2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_INTEREST_NOTHING_NEW",
                    "There is no interest to charge that earlier notes haven't already billed.");
        }
        UUID branch = branch(tenantId, branchId);
        var fy = years.forBranchOn(branch, day).orElseThrow(PartyAdjustmentService::noYear);
        String docNo = numbers.next(branch, "INN", fy.id(), null).number();
        Instant now = clock.instant();
        UUID id = Uuids.v7();
        store.insert(tenantId, new NewRow(id, branch, fy.id(), INTEREST_NOTE, docNo, day, customerId, null, amount, day,
                f.ratePct(), f.basis(), linesJson(f, already), note, key, key == null ? null : hash), userId, now);
        UUID customerLedger = customerLedger(tenantId, customerId, f.customerName(), userId, now);
        UUID income = vouchers.systemLedger(tenantId, rules.code(tenantId, "INTEREST_NOTE", "INCOME", day), userId, now);
        postVoucher(tenantId, branch, "INTEREST_NOTE", day, id, "Interest note " + docNo,
                List.of(new Entry(customerLedger, "DR", amount), new Entry(income, "CR", amount)), userId, now);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("docNo", docNo);
        after.put("customerId", customerId);
        after.put("amount", amount.toPlainString());
        after.put("asOf", day.toString());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PARTY_ADJUSTMENT, id,
                "Interest note " + docNo + " of " + money(amount) + " to " + f.customerName()).after(after));
        return new Created(view(store.find(tenantId, id).orElseThrow(PartyAdjustmentService::notFound)), false);
    }

    // ------------------------------------------------------------------ reverse

    @Transactional
    public View reverse(UUID id, String reason) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty() || why.length() > 200 || why.chars().anyMatch(Character::isISOControl)) {
            throw bad("ACCOUNTING_REVERSAL_REASON", "Say why it is reversed, in up to 200 characters.", "reason");
        }
        Row row = store.find(tenantId, id).orElseThrow(PartyAdjustmentService::notFound);
        store.lock("party_adjustment:party:" + tenantId + ":" + row.customerId());
        row = store.find(tenantId, id).orElseThrow(PartyAdjustmentService::notFound);
        if ("REVERSED".equals(row.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_ADJUSTMENT_REVERSED", "This document is already reversed.");
        }
        Instant now = clock.instant();
        var original = vouchers.find(tenantId, SOURCE, id, row.kind());
        if (original.isPresent()) {
            List<Entry> flipped = vouchers.entries(tenantId, original.get().id()).stream()
                    .map(e -> new Entry(e.ledgerId(), "DR".equals(e.side()) ? "CR" : "DR", e.amount())).toList();
            postVoucher(tenantId, row.branchId(), row.kind() + "_REVERSAL", today(), id, "Reversal of " + row.docNo(), flipped,
                    userId, now);
        }
        store.markReversed(tenantId, id, why, userId, now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PARTY_ADJUSTMENT, id, "Reversed " + row.docNo())
                .before(Map.of("status", "POSTED")).after(Map.of("status", "REVERSED", "reason", why)));
        return view(store.find(tenantId, id).orElseThrow(PartyAdjustmentService::notFound));
    }

    // ------------------------------------------------------------------ helpers

    private Optional<Created> replay(UUID tenantId, UUID userId, String key, String hash) {
        if (key == null) {
            return Optional.empty();
        }
        store.lock("party_adjustment:key:" + tenantId + ":" + userId + ":" + key);
        return store.findByKey(tenantId, userId, key).map(earlier -> {
            if (!hash.equals(earlier.requestHash())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                        "This Idempotency-Key was already used for a different document.");
            }
            return new Created(view(earlier), true);
        });
    }

    /** Both balances are already after the contras posted so far (they are documents of both ledgers). */
    private static BigDecimal room(PartyBalances.ContraLimits l, BigDecimal done) {
        return l.receivable().min(l.payable()).max(BigDecimal.ZERO);
    }

    private UUID customerLedger(UUID tenantId, UUID customerId, String name, UUID userId, Instant now) {
        return vouchers.partyLedger(tenantId, customerId, "CUS-" + customerId.toString().substring(0, 8), name, "ASSET",
                userId, now);
    }

    private void postVoucher(UUID tenantId, UUID branchId, String type, LocalDate date, UUID sourceId, String narration,
            List<Entry> entries, UUID userId, Instant now) {
        UUID v = vouchers.insert(tenantId, branchId, type, date, SOURCE, sourceId, narration, entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, v, narration)
                .after(Map.of("type", type, "lines", entries.size())));
    }

    private UUID branch(UUID tenantId, UUID branchId) {
        var all = branches.branches(tenantId);
        if (branchId != null) {
            return all.stream().filter(b -> b.id().equals(branchId)).findFirst().orElseThrow(() -> new MarunthagamException(
                    HttpStatus.NOT_FOUND, "ACCOUNTING_BRANCH_NOT_FOUND", "This branch doesn't exist.")).id();
        }
        if (all.size() == 1) {
            return all.get(0).id();
        }
        throw bad("ACCOUNTING_BRANCH_REQUIRED", "Choose the branch.", "branchId");
    }

    /** The snapshot kept on the note. Built by hand: every value is a number, a date or a document number, escaped. */
    private static String linesJson(PartyBalances.InterestFigures f, BigDecimal already) {
        StringBuilder sb = new StringBuilder("{\"alreadyCharged\":\"").append(money(already)).append("\",\"totalInterest\":\"")
                .append(money(f.totalInterest())).append("\",\"lines\":[");
        boolean first = true;
        for (var l : f.lines()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append("{\"docNo\":\"").append(escape(l.docNo())).append("\",\"dueDate\":\"").append(l.dueDate())
                    .append("\",\"openAmount\":\"").append(money(l.openAmount())).append("\",\"daysOverdue\":")
                    .append(l.daysOverdue()).append(",\"interest\":\"").append(money(l.interest())).append("\"}");
        }
        return sb.append("]}").toString();
    }

    private static String escape(String v) {
        StringBuilder sb = new StringBuilder();
        for (char c : v.toCharArray()) {
            if (c == '"' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c < 0x20) {
                sb.append(String.format("\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private View view(Row r) {
        List<LineView> lines = INTEREST_NOTE.equals(r.kind()) ? store.lines(TenantContext.requireTenantId(), r.id()).stream()
                .map(x -> new LineView(x.docNo(), x.dueDate(), x.openAmount(), x.daysOverdue(), x.interest())).toList() : List.of();
        String already = r.alreadyCharged();
        List<String> notes = INTEREST_NOTE.equals(r.kind())
                ? List.of("Interest only. GST on interest is not included: add it on the tax invoice until the rule is confirmed (R-06).",
                        "Earlier notes already billed " + (already == null ? "0.00" : already) + " of this customer's interest.")
                : List.of("Both balances fall by this amount. The two ledgers keep their own entries.");
        return new View(r.id(), r.kind(), r.docNo(), r.docDate(), r.branchId(), r.branchName(), r.customerId(),
                r.customerName(), r.supplierId(), r.supplierName(), money(r.amount()), r.status(), r.narration(),
                r.interestAsOf(), r.interestPct() == null ? null : r.interestPct().stripTrailingZeros().toPlainString(),
                r.interestBasis(), lines, r.reversedAt(), r.reversalReason(), notes);
    }

    private static BigDecimal amount(String text) {
        BigDecimal v;
        try {
            v = new BigDecimal(text == null ? "" : text.trim());
        } catch (NumberFormatException e) {
            throw bad("ACCOUNTING_AMOUNT_INVALID", "Enter the amount as a number, like 1250.50.", "amount");
        }
        if (v.signum() <= 0 || v.scale() > 2 || v.compareTo(LIMIT) >= 0) {
            throw bad("ACCOUNTING_AMOUNT_INVALID", "The amount must be above 0, with at most 2 decimals.", "amount");
        }
        return v.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String text(String v, String field) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.trim();
        if (t.length() > 200 || t.chars().anyMatch(Character::isISOControl)) {
            throw bad("ACCOUNTING_NARRATION_INVALID", "The note can be up to 200 characters, without line breaks.", field);
        }
        return t;
    }

    private static String hash(Object... parts) {
        try {
            var md = MessageDigest.getInstance("SHA-256");
            StringBuilder sb = new StringBuilder();
            for (Object p : parts) {
                sb.append(p).append('\u001f');
            }
            return HexFormat.of().formatHex(md.digest(sb.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static UUID userId() {
        return TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message).setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_ADJUSTMENT_NOT_FOUND", "This document doesn't exist.");
    }

    private static MarunthagamException notLinked() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_CONTRA_NOT_LINKED",
                "This business is not linked as both a customer and a supplier.");
    }

    private static MarunthagamException noYear() {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_NO_FINANCIAL_YEAR",
                "There is no financial year for that date. Ask the owner to set up the books.");
    }
}

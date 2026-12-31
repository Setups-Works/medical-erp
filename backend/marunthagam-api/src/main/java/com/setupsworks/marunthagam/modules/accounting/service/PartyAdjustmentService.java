package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.Function;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.api.PartyBalances.ContraLimits;
import com.setupsworks.marunthagam.modules.accounting.api.PartyBalances.InterestFigures;
import com.setupsworks.marunthagam.modules.accounting.api.PartyBalances;
import com.setupsworks.marunthagam.modules.accounting.domain.InterestSnapshot;
import com.setupsworks.marunthagam.modules.accounting.domain.PartyAdjustment;
import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;
import com.setupsworks.marunthagam.modules.accounting.dto.request.ContraRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.InterestNoteRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.ContraAvailableResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.PartyAdjustmentListResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.PartyAdjustmentResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.mapper.PartyAdjustmentMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.PartyAdjustmentRepository.Names;
import com.setupsworks.marunthagam.modules.accounting.repository.PartyAdjustmentRepository;
import com.setupsworks.marunthagam.modules.accounting.service.DocumentNumbers.Numbered;
import com.setupsworks.marunthagam.modules.accounting.service.VoucherBook.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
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

    private static final String CONTRA = PartyAdjustment.CONTRA;
    private static final String INTEREST_NOTE = PartyAdjustment.INTEREST_NOTE;
    private static final List<String> KINDS = List.of(CONTRA, INTEREST_NOTE);
    private static final String SOURCE = "PARTY_ADJUSTMENT";
    private static final int TEXT_MAX = 200;
    private static final Limit LISTED = Limit.of(200);
    private static final BigDecimal LIMIT = new BigDecimal("100000000000000");
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    /** {@code replayed}: the same Idempotency-Key was used before; the earlier document is returned. */
    public record Created(PartyAdjustmentResponse document, boolean replayed) {
    }

    private final PartyAdjustmentRepository adjustments;
    private final LedgerAccountRepository locks;
    private final VoucherBook vouchers;
    private final PartyBalances balances;
    private final SupplierLookup suppliers;
    private final SettingsFacade settings;
    private final DocumentNumbers numbers;
    private final PostingRuleService rules;
    private final PartyAdjustmentMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyAdjustmentService(PartyAdjustmentRepository adjustments, LedgerAccountRepository locks, VoucherBook vouchers,
            PartyBalances balances, SupplierLookup suppliers, SettingsFacade settings, DocumentNumbers numbers,
            PostingRuleService rules, PartyAdjustmentMapper mapper, AuditRecorder audit, Clock clock) {
        this.adjustments = adjustments;
        this.locks = locks;
        this.vouchers = vouchers;
        this.balances = balances;
        this.suppliers = suppliers;
        this.settings = settings;
        this.numbers = numbers;
        this.rules = rules;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public PartyAdjustmentListResponse list(String kind, UUID customerId) {
        if (kind != null && !KINDS.contains(kind)) {
            throw refused("ACCOUNTING_ADJUSTMENT_KIND", "Choose CONTRA or INTEREST_NOTE.", "kind");
        }
        UUID tenantId = TenantContext.requireTenantId();
        List<String> kinds = kind == null ? KINDS : List.of(kind);
        List<PartyAdjustment> found = customerId == null ? adjustments.findLatest(tenantId, kinds, LISTED)
                : adjustments.findLatestOf(tenantId, customerId, kinds, LISTED);
        Map<UUID, Names> names = found.isEmpty() ? Map.of() : adjustments.findNames(tenantId,
                found.stream().map(PartyAdjustment::getId).toList()).stream()
                .collect(Collectors.toMap(Names::getId, Function.identity()));
        boolean on = CONTRA.equals(kind) ? settings.flag("party.contra_enabled")
                : INTEREST_NOTE.equals(kind) && settings.flag("party.interest_note_enabled");
        return new PartyAdjustmentListResponse(found.stream().map(a -> response(a, names.get(a.getId()))).toList(), on);
    }

    @Transactional(readOnly = true)
    public PartyAdjustmentResponse get(UUID id) {
        return response(adjustments.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(PartyAdjustmentService::notFound));
    }

    /** How much of a linked business's two balances can still be set off. */
    @Transactional(readOnly = true)
    public ContraAvailableResponse available(UUID partyId, LocalDate asOf) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate day = asOf == null ? today() : asOf;
        ContraLimits limits = limits(tenantId, partyId, day);
        return mapper.toAvailable(limits, day, alreadyPosted(tenantId, limits.customerId(), CONTRA), room(limits));
    }

    // ------------------------------------------------------------------ contra

    @Transactional
    public Created contra(ContraRequest r, String key) {
        if (!settings.flag("party.contra_enabled")) {
            throw AccountingErrors.refused("ACCOUNTING_CONTRA_OFF",
                    "Setting one balance against the other is switched off. Turn it on in Settings first.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        BigDecimal amount = amount(r.amount());
        String note = note(r.narration());
        LocalDate day = day(r.date(), "date");
        String hash = hash(CONTRA, r.partyId(), r.branchId(), day, amount.toPlainString(), note);
        Optional<Created> replay = replay(tenantId, userId, key, hash);
        if (replay.isPresent()) {
            return replay.get();
        }
        lockParty(tenantId, r.partyId());
        ContraLimits limits = limits(tenantId, r.partyId(), day);
        // Both ids of the pair share one lock, so a contra from either side cannot race.
        lockParty(tenantId, limits.customerId());
        BigDecimal room = room(limits);
        if (amount.compareTo(room) > 0) {
            throw refused("ACCOUNTING_CONTRA_EXCEEDS", room.signum() == 0
                    ? "There is nothing to set off: one side of this business owes nothing."
                    : "You can set off at most " + AmountText.two(room) + ".", "amount");
        }
        SupplierRef supplier = suppliers.find(tenantId, limits.supplierId())
                .orElseThrow(AccountingErrors::supplierNotFound);
        Numbered number = numbers.next(branch(tenantId, r.branchId()), "CNT", day);
        Instant now = clock.instant();
        PartyAdjustment contra = adjustments.saveAndFlush(new PartyAdjustment(tenantId, number.branchId(),
                number.yearId(), CONTRA, number.docNo(), day, limits.customerId(), limits.supplierId(), amount, note, key,
                key == null ? null : hash, userId, now));
        UUID supplierLedger = vouchers.supplierLedger(tenantId, supplier.id(),
                PurchaseVoucherPoster.supplierCode(supplier), supplier.name(), userId, now);
        UUID customerLedger = customerLedger(tenantId, limits.customerId(), limits.customerName(), userId, now);
        post(contra, CONTRA, day, "Contra " + contra.getDocNo(),
                List.of(new Entry(supplierLedger, "DR", amount), new Entry(customerLedger, "CR", amount)), userId, now);
        Map<String, Object> after = facts(contra);
        after.put("supplierId", contra.getSupplierId());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PARTY_ADJUSTMENT, contra.getId(),
                "Contra " + contra.getDocNo() + " of " + AmountText.two(amount) + " between " + limits.customerName()
                        + " and " + limits.supplierName()).after(after));
        return new Created(response(contra), false);
    }

    // ------------------------------------------------------------------ interest note

    @Transactional
    public Created interestNote(InterestNoteRequest r, String key) {
        if (!settings.flag("party.interest_note_enabled")) {
            throw AccountingErrors.refused("ACCOUNTING_INTEREST_NOTE_OFF",
                    "Interest debit notes are switched off. Turn them on in Settings first.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        String note = note(r.narration());
        LocalDate day = day(r.asOf(), "asOf");
        String hash = hash(INTEREST_NOTE, r.customerId(), r.branchId(), day, "", note);
        Optional<Created> replay = replay(tenantId, userId, key, hash);
        if (replay.isPresent()) {
            return replay.get();
        }
        lockParty(tenantId, r.customerId());
        InterestFigures figures = balances.interest(tenantId, r.customerId(), day);
        // What earlier notes charged is not charged twice: the note is the interest now less what is already billed.
        BigDecimal already = alreadyPosted(tenantId, r.customerId(), INTEREST_NOTE);
        BigDecimal amount = figures.totalInterest().subtract(already).setScale(2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            throw AccountingErrors.refused("ACCOUNTING_INTEREST_NOTHING_NEW",
                    "There is no interest to charge that earlier notes haven't already billed.");
        }
        Numbered number = numbers.next(branch(tenantId, r.branchId()), "INN", day);
        Instant now = clock.instant();
        PartyAdjustment draft = new PartyAdjustment(tenantId, number.branchId(), number.yearId(), INTEREST_NOTE,
                number.docNo(), day, r.customerId(), null, amount, note, key, key == null ? null : hash, userId, now);
        draft.chargeInterest(day, figures.ratePct(), figures.basis(), new InterestSnapshot(AmountText.two(already),
                AmountText.two(figures.totalInterest()), figures.lines().stream().map(mapper::toSnapshot).toList()));
        PartyAdjustment document = adjustments.saveAndFlush(draft);
        UUID customerLedger = customerLedger(tenantId, r.customerId(), figures.customerName(), userId, now);
        UUID income = vouchers.systemLedger(tenantId, rules.code(tenantId, "INTEREST_NOTE", "INCOME", day), userId, now);
        post(document, INTEREST_NOTE, day, "Interest note " + document.getDocNo(),
                List.of(new Entry(customerLedger, "DR", amount), new Entry(income, "CR", amount)), userId, now);
        Map<String, Object> after = facts(document);
        after.put("asOf", day.toString());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PARTY_ADJUSTMENT, document.getId(),
                "Interest note " + document.getDocNo() + " of " + AmountText.two(amount) + " to "
                        + figures.customerName()).after(after));
        return new Created(response(document), false);
    }

    // ------------------------------------------------------------------ reverse

    @Transactional
    public PartyAdjustmentResponse reverse(UUID id, String reasonText) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        String reason = reasonText == null ? "" : reasonText.trim();
        if (reason.isEmpty() || !fits(reason)) {
            throw refused("ACCOUNTING_REVERSAL_REASON", "Say why it is reversed, in up to 200 characters.", "reason");
        }
        PartyAdjustment document = adjustments.findForUpdate(tenantId, id)
                .orElseThrow(PartyAdjustmentService::notFound);
        if (document.isReversed()) {
            throw AccountingErrors.conflict("ACCOUNTING_ADJUSTMENT_REVERSED", "This document is already reversed.");
        }
        Instant now = clock.instant();
        vouchers.mirror(tenantId, SOURCE, id, document.getKind()).ifPresent(mirror -> post(document,
                document.getKind() + Voucher.REVERSAL, today(), "Reversal of " + document.getDocNo(), mirror, userId,
                now));
        document.reverse(reason, userId, now);
        adjustments.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PARTY_ADJUSTMENT, id,
                "Reversed " + document.getDocNo())
                .before(Map.of("status", "POSTED")).after(Map.of("status", "REVERSED", "reason", reason)));
        return response(document);
    }

    // ------------------------------------------------------------------ helpers

    private Optional<Created> replay(UUID tenantId, UUID userId, String key, String hash) {
        if (key == null) {
            return Optional.empty();
        }
        locks.lock("party_adjustment:key:" + tenantId + ":" + userId + ":" + key);
        return adjustments.findByTenantIdAndCreatedByAndIdempotencyKey(tenantId, userId, key).map(earlier -> {
            if (!hash.equals(earlier.getRequestHash())) {
                throw AccountingErrors.refused("COMMON_IDEMPOTENCY_MISMATCH",
                        "This Idempotency-Key was already used for a different document.");
            }
            return new Created(response(earlier), true);
        });
    }

    /** Two documents cannot both use the same balance. */
    private void lockParty(UUID tenantId, UUID partyId) {
        locks.lock("party_adjustment:party:" + tenantId + ":" + partyId);
    }

    private ContraLimits limits(UUID tenantId, UUID partyId, LocalDate day) {
        return balances.contraLimits(tenantId, partyId, day).orElseThrow(() ->
                AccountingErrors.notFound("ACCOUNTING_CONTRA_NOT_LINKED",
                        "This business is not linked as both a customer and a supplier."));
    }

    /** Both balances are already after the contras posted so far (they are documents of both ledgers). */
    private static BigDecimal room(ContraLimits limits) {
        return limits.receivable().min(limits.payable()).max(BigDecimal.ZERO);
    }

    private BigDecimal alreadyPosted(UUID tenantId, UUID customerId, String kind) {
        return Decimals.orZero(adjustments.sumPosted(tenantId, customerId, kind));
    }

    private UUID customerLedger(UUID tenantId, UUID customerId, String name, UUID userId, Instant now) {
        return vouchers.customerLedger(tenantId, customerId, "CUS-" + customerId.toString().substring(0, 8), name,
                userId, now);
    }

    private void post(PartyAdjustment document, String type, LocalDate date, String narration, List<Entry> entries,
            UUID userId, Instant now) {
        UUID voucher = vouchers.insert(document.getTenantId(), document.getBranchId(), type, date, SOURCE,
                document.getId(), narration, entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, voucher, narration)
                .after(Map.of("type", type, "lines", entries.size())));
    }

    private UUID branch(UUID tenantId, UUID wanted) {
        return numbers.branch(tenantId, wanted).orElseThrow(() ->
                refused("ACCOUNTING_BRANCH_REQUIRED", "Choose the branch.", "branchId"));
    }

    private static Map<String, Object> facts(PartyAdjustment document) {
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("docNo", document.getDocNo());
        facts.put("customerId", document.getCustomerId());
        facts.put("amount", document.getAmount().toPlainString());
        return facts;
    }

    private PartyAdjustmentResponse response(PartyAdjustment document) {
        return response(document, adjustments.findNames(document.getTenantId(), List.of(document.getId())).getFirst());
    }

    private PartyAdjustmentResponse response(PartyAdjustment document, Names names) {
        InterestSnapshot interest = document.getInterest();
        if (interest == null) {
            return mapper.toResponse(document, names, List.of(),
                    List.of("Both balances fall by this amount. The two ledgers keep their own entries."));
        }
        String already = interest.alreadyCharged() == null ? "0.00" : interest.alreadyCharged();
        return mapper.toResponse(document, names, mapper.toLines(interest.lines()),
                List.of("Interest only. GST on interest is not included: add it on the tax invoice until the rule is "
                        + "confirmed (R-06).",
                        "Earlier notes already billed " + already + " of this customer's interest."));
    }

    private static BigDecimal amount(String text) {
        BigDecimal v;
        try {
            v = new BigDecimal(text == null ? "" : text.trim());
        } catch (NumberFormatException e) {
            throw refused("ACCOUNTING_AMOUNT_INVALID", "Enter the amount as a number, like 1250.50.", "amount");
        }
        if (v.signum() <= 0 || v.scale() > 2 || v.compareTo(LIMIT) >= 0) {
            throw refused("ACCOUNTING_AMOUNT_INVALID", "The amount must be above 0, with at most 2 decimals.", "amount");
        }
        return v.setScale(2, RoundingMode.UNNECESSARY);
    }

    private LocalDate day(LocalDate asked, String field) {
        LocalDate day = asked == null ? today() : asked;
        if (day.isAfter(today())) {
            throw refused("ACCOUNTING_DATE_INVALID", "The date can't be in the future.", field);
        }
        return day;
    }

    private static String note(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        if (!fits(text.trim())) {
            throw refused("ACCOUNTING_NARRATION_INVALID",
                    "The note can be up to 200 characters, without line breaks.", "narration");
        }
        return text.trim();
    }

    private static boolean fits(String text) {
        return text.length() <= TEXT_MAX && text.chars().noneMatch(Character::isISOControl);
    }

    /** Documents made before keep theirs, so the order and separator here must stay. */
    private static String hash(Object... parts) {
        StringBuilder content = new StringBuilder();
        for (Object part : parts) {
            content.append(part).append('\u001f');
        }
        return Fingerprint.of(content.toString());
    }

    private static UUID userId() {
        return TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private static MarunthagamException refused(String code, String message, String field) {
        return AccountingErrors.refused(code, message).setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return AccountingErrors.notFound("ACCOUNTING_ADJUSTMENT_NOT_FOUND", "This document doesn't exist.");
    }
}
